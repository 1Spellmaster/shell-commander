package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;

import java.io.IOException;

/**
 * Обробник, що не виконує жодних команд: на кожен запит відповідає помилкою.
 * Використовується, доки до сервера не підключено інтерпретатор команд оболонки.
 */
public final class UnsupportedRequestHandler implements RequestHandler {

    @Override
    public void handle(Session session, ClientMessage request) throws IOException {
        ErrorResponse error = switch (request) {
            case CommandRequest c -> new ErrorResponse(c.id(), ErrorCode.SYNTAX_ERROR,
                    "Невідома команда «" + c.command().strip() + "»");
            case CancelRequest c -> new ErrorResponse(c.id(), ErrorCode.INVALID_ARGUMENT,
                    "Немає операції із запитом " + c.targetId());
            case ConflictDecision c -> new ErrorResponse(c.id(), ErrorCode.INVALID_ARGUMENT,
                    "Немає операції із запитом " + c.targetId());
            case LoginRequest l -> new ErrorResponse(l.id(), ErrorCode.INVALID_ARGUMENT, "Вхід уже виконано");
        };
        session.send(error);
    }
}
