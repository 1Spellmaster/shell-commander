package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.util.function.Consumer;

/**
 * Стан файлової операції — шаблон State. Типова поведінка — подія в цьому стані неможлива
 * або не має наслідків; кожен стан перевизначає лише дозволене в ньому.
 */
abstract sealed class LifecycleState permits CreatedState, RunningState, FinishedState {

    /** Значення стану для протоколу й журналу. */
    abstract OperationState kind();

    void start(OperationLifecycle operation) {
        throw notAllowed("почати");
    }

    void complete(OperationLifecycle operation, boolean withFailures) {
        throw notAllowed("завершити");
    }

    void fail(OperationLifecycle operation) {
        throw notAllowed("завершити з помилкою");
    }

    boolean cancel(OperationLifecycle operation) {
        return false;
    }

    boolean canContinue() {
        return false;
    }

    void report(ProgressResponse progress, Consumer<ServerMessage> client) {
        // хід виконання повідомляє лише операція, що виконується
    }

    ConflictAction resolveConflict(ConflictResponse question, Consumer<ServerMessage> client) {
        return null;
    }

    boolean decide(ConflictAction action, boolean applyToAll) {
        return false;
    }

    void confirmContinue(FailureResponse notice, Consumer<ServerMessage> client) {
        // зупиняється через помилку лише операція, що виконується
    }

    boolean proceed(boolean applyToAll) {
        return false;
    }

    /** Дії під час виходу зі стану. */
    void onExit() {
    }

    private IllegalStateException notAllowed(String event) {
        return new IllegalStateException(
                "Не можна " + event + " операцію в стані «" + kind().title() + "»");
    }
}
