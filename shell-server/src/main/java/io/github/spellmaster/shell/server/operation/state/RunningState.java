package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Операція виконується: повідомляє про хід, запитує користувача про конфлікти імен і зупиняється
 * на помилках об'єктів. Дані, що мають сенс лише тут (очікувана відповідь, рішення «для всіх»), зберігає
 * сам стан; вихід із нього звільняє потік, який чекає на відповідь.
 */
final class RunningState extends LifecycleState {

    private CompletableFuture<ConflictAction> awaited;
    private ConflictAction actionForAll;
    private CompletableFuture<Void> paused;
    private boolean continueForAll;
    private boolean left;

    @Override
    OperationState kind() {
        return OperationState.RUNNING;
    }

    @Override
    boolean canContinue() {
        return true;
    }

    @Override
    void complete(OperationLifecycle operation, boolean withFailures) {
        operation.transitionTo(withFailures ? new FailedState() : new CompletedState());
    }

    @Override
    void fail(OperationLifecycle operation) {
        operation.transitionTo(new FailedState());
    }

    @Override
    boolean cancel(OperationLifecycle operation) {
        operation.transitionTo(new CancelledState());
        return true;
    }

    @Override
    void report(ProgressResponse progress, Consumer<ServerMessage> client) {
        client.accept(progress);
    }

    @Override
    ConflictAction resolveConflict(ConflictResponse question, Consumer<ServerMessage> client) {
        CompletableFuture<ConflictAction> answer = new CompletableFuture<>();
        synchronized (this) {
            if (left) {
                return null;
            }
            if (actionForAll != null) {
                return actionForAll;
            }
            awaited = answer;
        }
        client.accept(question);
        return answer.join();  // до рішення користувача або виходу зі стану
    }

    @Override
    synchronized boolean decide(ConflictAction action, boolean applyToAll) {
        if (awaited == null) {
            return false;
        }
        if (applyToAll) {
            actionForAll = action;
        }
        awaited.complete(action);
        awaited = null;
        return true;
    }

    @Override
    void confirmContinue(FailureResponse notice, Consumer<ServerMessage> client) {
        CompletableFuture<Void> answer = new CompletableFuture<>();
        synchronized (this) {
            if (left || continueForAll) {
                return;
            }
            paused = answer;
        }
        client.accept(notice);
        answer.join();  // до «Продовжити» або виходу зі стану
    }

    @Override
    synchronized boolean proceed(boolean applyToAll) {
        if (paused == null) {
            return false;
        }
        continueForAll = applyToAll;
        paused.complete(null);
        paused = null;
        return true;
    }

    @Override
    synchronized void onExit() {
        left = true;
        if (awaited != null) {
            awaited.complete(null);
            awaited = null;
        }
        if (paused != null) {
            paused.complete(null);
            paused = null;
        }
    }
}
