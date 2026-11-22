package io.github.spellmaster.shell.common.protocol;

import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;
import io.github.spellmaster.shell.common.protocol.message.Message;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonCodecTest {

    private final JsonCodec codec = new JsonCodec();

    static List<Message> samples() {
        return Samples.all();
    }

    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("samples")
    void everyMessageSurvivesRoundTrip(Message message) throws InvalidMessageException {
        String json = codec.encode(message);
        Message decoded = message instanceof ClientMessage ? codec.decodeClient(json) : codec.decodeServer(json);
        assertEquals(message, decoded);
    }

    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("samples")
    void encodedMessageIsOneLineStartingWithType(Message message) {
        String json = codec.encode(message);
        assertFalse(json.contains("\n") || json.contains("\r"), json);
        assertTrue(json.startsWith("{\"type\":\"" + MessageType.of(message).wireName() + "\","), json);
    }

    @Test
    void commandJsonLooksAsDocumented() {
        String json = codec.encode(new CommandRequest(7, "cd \"C:\\Мої документи\""));
        assertEquals("{\"type\":\"command\",\"id\":7,\"command\":\"cd \\\"C:\\\\Мої документи\\\"\"}", json);
    }

    @Test
    void errorWithoutTextGetsDefaultDescription() throws InvalidMessageException {
        ServerMessage m = codec.decodeServer("{\"type\":\"error\",\"requestId\":3,\"code\":\"ACCESS_DENIED\"}");
        assertEquals(new ErrorResponse(3, ErrorCode.ACCESS_DENIED, "Немає доступу"), m);
    }

    @Test
    void failureWithoutObjectIsRejected() {
        assertThrows(InvalidMessageException.class,
                () -> codec.decodeServer("{\"type\":\"failure\",\"requestId\":2}"));
    }

    @Test
    void unknownFieldsAreIgnored() throws InvalidMessageException {
        ClientMessage m = codec.decodeClient("{\"type\":\"command\",\"id\":1,\"command\":\"dir\",\"extra\":true}");
        assertEquals(new CommandRequest(1, "dir"), m);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "не json",
            "[1, 2]",
            "{\"id\": 1, \"command\": \"dir\"}",
            "{\"type\": \"teleport\", \"id\": 1}",
            "{\"type\": \"command\", \"id\": 1}",
            "{\"type\": \"conflict-decision\", \"id\": 2, \"targetId\": 1, \"action\": \"EXPLODE\"}",
            "{\"type\": \"login-ok\", \"requestId\": 1, \"login\": \"admin\"}",
            "{\"type\": \"command\", \"id\": 1, \"command\": \"dir\"} {\"type\": \"command\"}",
    })
    void serverRejectsInvalidMessages(String json) {
        assertThrows(InvalidMessageException.class, () -> codec.decodeClient(json));
    }

    @Test
    void clientRejectsClientMessageAndBadTime() {
        InvalidMessageException e = assertThrows(InvalidMessageException.class,
                () -> codec.decodeServer("{\"type\":\"command\",\"id\":1,\"command\":\"dir\"}"));
        assertEquals("Повідомлення «command» не може надходити від сервера", e.getMessage());
        assertThrows(InvalidMessageException.class, () -> codec.decodeServer(
                "{\"type\":\"search-results\",\"requestId\":1,\"found\":[{\"name\":\"a\",\"path\":\"C:\\\\a\","
                        + "\"directory\":false,\"size\":1,\"modified\":\"вчора\",\"hidden\":false}]}"));
    }

    @Test
    void passwordIsNotPrinted() {
        String text = new LoginRequest(1, "admin", "qwerty").toString();
        assertFalse(text.contains("qwerty"), text);
    }
}
