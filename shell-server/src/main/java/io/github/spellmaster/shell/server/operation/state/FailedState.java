package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;

/** Операцію не вдалося виконати або частину об'єктів не оброблено. */
final class FailedState extends FinishedState {

    @Override
    OperationState kind() {
        return OperationState.FAILED;
    }
}
