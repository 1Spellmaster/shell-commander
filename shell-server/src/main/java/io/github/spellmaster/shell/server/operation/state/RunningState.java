package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/**
 * Операція виконується: повідомляє про хід і запитує користувача про конфлікти імен. Дані, що мають
 * сенс лише тут (очікуване рішення, дія «для всіх»), зберігає сам стан; вихід із нього звільняє потік,
 * який чекає на відповідь.
 */
final class RunningState extends LifecycleState {

    private CompletableFuture<ConflictAction> awaited;
    private ConflictAction actionForAll;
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
    synchronized void onExit() {
        left = true;
        if (awaited != null) {
            awaited.complete(null);
            awaited = null;
        }
    }
}
