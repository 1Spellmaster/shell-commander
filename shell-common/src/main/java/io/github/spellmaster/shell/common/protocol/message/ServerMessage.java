package io.github.spellmaster.shell.common.protocol.message;

/**
 * Повідомлення від сервера до клієнта: відповідь на запит або подія виконання операції
 * (хід виконання, конфлікт імен, помилка об'єкта, частина результатів пошуку).
 */
public sealed interface ServerMessage extends Message
        permits LoginResponse, DirectoryResponse, DrivesResponse, ProgressResponse, ConflictResponse,
        FailureResponse, FailuresResponse, SearchResponse, OperationResponse, LogResponse, BookmarksResponse,
        TextResponse, ErrorResponse {

    /**
     * Номер запиту клієнта, якого стосується повідомлення;
     * {@link io.github.spellmaster.shell.common.protocol.Protocol#NO_REQUEST}, якщо повідомлення не пов'язане із запитом.
     */
    long requestId();
}
