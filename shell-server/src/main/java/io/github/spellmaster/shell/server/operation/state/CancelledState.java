package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;

/**
 * Операцію скасовано (ФВ-16). Її потік дізнається про це не одразу, тому його події початку
 * й завершення тут допустимі, але стану не змінюють.
 */
final class CancelledState extends FinishedState {

    @Override
    OperationState kind() {
        return OperationState.CANCELLED;
    }

    @Override
    void start(OperationLifecycle operation) {
        // скасовано раніше, ніж потік устиг почати
    }

    @Override
    void complete(OperationLifecycle operation, boolean withFailures) {
        // скасування важливіше за результат
    }

    @Override
    void fail(OperationLifecycle operation) {
        // скасування важливіше за результат
    }
}
