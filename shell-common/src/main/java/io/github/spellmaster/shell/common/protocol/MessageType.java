package io.github.spellmaster.shell.common.protocol;

import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.ContinueRequest;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.common.protocol.message.Message;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;

import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Типи повідомлень протоколу: значення поля {@code type} у JSON і відповідний клас. */
public enum MessageType {
    // клієнт → сервер
    LOGIN("login", LoginRequest.class),
    COMMAND("command", CommandRequest.class),
    CANCEL("cancel", CancelRequest.class),
    CONFLICT_DECISION("conflict-decision", ConflictDecision.class),
    CONTINUE("continue", ContinueRequest.class),
    // сервер → клієнт
    LOGIN_OK("login-ok", LoginResponse.class),
    DIRECTORY("directory", DirectoryResponse.class),
    DRIVES("drives", DrivesResponse.class),
    PROGRESS("progress", ProgressResponse.class),
    CONFLICT("conflict", ConflictResponse.class),
    FAILURE("failure", FailureResponse.class),
    FAILURES("failures", FailuresResponse.class),
    SEARCH_RESULTS("search-results", SearchResponse.class),
    OPERATION("operation", OperationResponse.class),
    LOG("log", LogResponse.class),
    BOOKMARKS("bookmarks", BookmarksResponse.class),
    TEXT("text", TextResponse.class),
    ERROR("error", ErrorResponse.class);

    private static final Map<String, MessageType> BY_NAME = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(MessageType::wireName, Function.identity()));
    private static final Map<Class<?>, MessageType> BY_CLASS = Arrays.stream(values())
            .collect(Collectors.toUnmodifiableMap(MessageType::messageClass, Function.identity()));

    private final String wireName;
    private final Class<? extends Message> messageClass;

    MessageType(String wireName, Class<? extends Message> messageClass) {
        this.wireName = wireName;
        this.messageClass = messageClass;
    }

    /** Значення поля {@code type} у JSON. */
    public String wireName() {
        return wireName;
    }

    /** Клас повідомлення. */
    public Class<? extends Message> messageClass() {
        return messageClass;
    }

    /** {@code true} для повідомлень від клієнта до сервера. */
    public boolean fromClient() {
        return ClientMessage.class.isAssignableFrom(messageClass);
    }

    /** Тип за значенням поля {@code type}. */
    public static Optional<MessageType> byWireName(String name) {
        return Optional.ofNullable(BY_NAME.get(name));
    }

    /** Тип повідомлення. */
    public static MessageType of(Message message) {
        MessageType type = BY_CLASS.get(message.getClass());
        if (type == null) {
            throw new IllegalArgumentException("Тип повідомлення не зареєстровано: " + message.getClass().getName());
        }
        return type;
    }
}
