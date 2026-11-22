package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;

/** Операцію створено, але її потік ще не почав роботу. */
final class CreatedState extends LifecycleState {

    @Override
    OperationState kind() {
        return OperationState.CREATED;
    }

    @Override
    void start(OperationLifecycle operation) {
        operation.transitionTo(new RunningState());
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
}
