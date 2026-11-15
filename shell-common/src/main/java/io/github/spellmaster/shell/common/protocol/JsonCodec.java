package io.github.spellmaster.shell.common.protocol;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.TypeAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.Message;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Map;

/**
 * Перетворення повідомлень протоколу на рядок JSON і назад (бібліотека Gson).
 *
 * <p>Повідомлення кодується одним рядком: першим іде поле {@code type} з назвою типу
 * ({@link MessageType}), далі — поля запису. Час передається як рядок ISO 8601
 * ({@code 2026-11-15T10:20:30Z}). Екземпляр безпечний для використання з кількох потоків.
 */
public final class JsonCodec {

    /** Назва поля з типом повідомлення. */
    public static final String TYPE_FIELD = "type";

    private final Gson gson = new GsonBuilder()
            .disableHtmlEscaping()
            .registerTypeAdapter(Instant.class, new InstantAdapter().nullSafe())
            .create();

    /** Кодує повідомлення в рядок JSON без символів переведення рядка. */
    public String encode(Message message) {
        MessageType type = MessageType.of(message);
        JsonObject out = new JsonObject();
        out.addProperty(TYPE_FIELD, type.wireName());
        for (Map.Entry<String, JsonElement> field : gson.toJsonTree(message).getAsJsonObject().entrySet()) {
            out.add(field.getKey(), field.getValue());
        }
        return gson.toJson(out);
    }

    /** Розбирає повідомлення, отримане сервером від клієнта. */
    public ClientMessage decodeClient(String json) throws InvalidMessageException {
        return decode(json, ClientMessage.class);
    }

    /** Розбирає повідомлення, отримане клієнтом від сервера. */
    public ServerMessage decodeServer(String json) throws InvalidMessageException {
        return decode(json, ServerMessage.class);
    }

    private <T extends Message> T decode(String json, Class<T> expected) throws InvalidMessageException {
        JsonObject object;
        try {
            JsonElement element = JsonParser.parseString(json);
            if (!element.isJsonObject()) {
                throw new InvalidMessageException("Повідомлення має бути об'єктом JSON");
            }
            object = element.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new InvalidMessageException("Повідомлення не є коректним JSON", e);
        }
        JsonElement typeField = object.remove(TYPE_FIELD);
        if (typeField == null || !typeField.isJsonPrimitive()) {
            throw new InvalidMessageException("У повідомленні немає поля «" + TYPE_FIELD + "»");
        }
        String name = typeField.getAsString();
        MessageType type = MessageType.byWireName(name)
                .orElseThrow(() -> new InvalidMessageException("Невідомий тип повідомлення «" + name + "»"));
        if (!expected.isAssignableFrom(type.messageClass())) {
            throw new InvalidMessageException("Повідомлення «" + name + "» не може надходити від "
                    + (type.fromClient() ? "сервера" : "клієнта"));
        }
        try {
            Message message = gson.fromJson(object, type.messageClass());
            return expected.cast(message);
        } catch (RuntimeException e) {
            throw new InvalidMessageException("Некоректні поля повідомлення «" + name + "»: " + rootCause(e), e);
        }
    }

    private static String rootCause(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
    }

    /** {@link Instant} ↔ рядок ISO 8601. */
    private static final class InstantAdapter extends TypeAdapter<Instant> {

        @Override
        public void write(JsonWriter out, Instant value) throws IOException {
            out.value(value.toString());
        }

        @Override
        public Instant read(JsonReader in) throws IOException {
            String text = in.nextString();
            try {
                return Instant.parse(text);
            } catch (DateTimeParseException e) {
                throw new JsonParseException("Некоректний час «" + text + "»", e);
            }
        }
    }
}
