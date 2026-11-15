package io.github.spellmaster.shell.common.protocol;

import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import org.junit.jupiter.api.Test;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageTypeTest {

    @Test
    void everyMessageClassIsRegisteredOnce() {
        Set<Class<?>> permitted = Stream.of(ClientMessage.class, ServerMessage.class)
                .flatMap(c -> Arrays.stream(c.getPermittedSubclasses()))
                .collect(Collectors.toSet());
        Set<Class<?>> registered = Arrays.stream(MessageType.values())
                .map(MessageType::messageClass)
                .collect(Collectors.toSet());
        assertEquals(permitted, registered);
        assertEquals(MessageType.values().length, registered.size());
    }

    @Test
    void wireNamesAreUniqueAndDirectionIsKnown() {
        Set<String> names = new HashSet<>();
        for (MessageType t : MessageType.values()) {
            assertTrue(names.add(t.wireName()), "повтор " + t.wireName());
            assertTrue(t.wireName().matches("[a-z]+(-[a-z]+)*"), t.wireName());
            assertEquals(ClientMessage.class.isAssignableFrom(t.messageClass()), t.fromClient());
            assertEquals(t, MessageType.byWireName(t.wireName()).orElseThrow());
        }
    }

    @Test
    void noMessageFieldClashesWithTypeDiscriminator() {
        for (MessageType t : MessageType.values()) {
            assertTrue(t.messageClass().isRecord(), t.messageClass() + " має бути record");
            for (RecordComponent c : t.messageClass().getRecordComponents()) {
                assertFalse(JsonCodec.TYPE_FIELD.equals(c.getName()), t.messageClass().getSimpleName());
            }
        }
    }
}
