package io.github.spellmaster.shell.server.operation;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

/** Операцію не можна виконати: некоректні параметри або недоступні об'єкти (виявляється на кроці перевірки). */
public class OperationException extends Exception {

    private final ErrorCode code;

    public OperationException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
