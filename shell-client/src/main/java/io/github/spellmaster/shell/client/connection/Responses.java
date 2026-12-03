package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;

/** Правила протоколу щодо того, коли запит отримав усі відповіді. */
public final class Responses {

    private Responses() {
    }

    /**
     * Чи останнє це повідомлення щодо запиту. Проміжні: хід виконання, запитання про конфлікт
     * і помилку, частини результатів пошуку й переліку помилок, частина великого каталогу.
     */
    public static boolean isFinal(ServerMessage message) {
        return switch (message) {
            case DirectoryResponse d -> !d.more();
            case ProgressResponse p -> false;
            case ConflictResponse c -> false;
            case FailureResponse f -> false;
            case FailuresResponse f -> false;
            case SearchResponse s -> false;
            case OperationResponse o -> true;
            case LoginResponse l -> true;
            case DrivesResponse d -> true;
            case LogResponse l -> true;
            case BookmarksResponse b -> true;
            case TextResponse t -> true;
            case ErrorResponse e -> true;
        };
    }
}
