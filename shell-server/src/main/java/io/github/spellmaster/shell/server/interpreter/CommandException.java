package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

/** Команду не вдалося розібрати або виконати; повідомлення — для користувача. */
public class CommandException extends Exception {

    private final ErrorCode code;

    public CommandException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public CommandException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /** Синтаксична помилка з позицією (номер символу від 1). */
    public static CommandException syntax(String message, int position) {
        return new CommandException(ErrorCode.SYNTAX_ERROR, message + " (позиція " + position + ")");
    }

    public ErrorCode code() {
        return code;
    }
}
