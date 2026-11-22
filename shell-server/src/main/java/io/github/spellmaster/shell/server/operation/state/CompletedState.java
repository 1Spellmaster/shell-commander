package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;

/** Усі об'єкти оброблено або пропущено за вибором користувача. */
final class CompletedState extends FinishedState {

    @Override
    OperationState kind() {
        return OperationState.COMPLETED;
    }
}
