package io.github.spellmaster.shell.common.protocol;

import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.Message;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MessageStreamTest {

    private final JsonCodec codec = new JsonCodec();

    private static ByteArrayInputStream input(String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void writtenMessagesAreReadBackInOrder() throws IOException {
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        List<Message> sent = Samples.all();
        try (MessageWriter writer = new MessageWriter(wire, codec)) {
            for (Message m : sent) {
                writer.write(m);
            }
        }
        String text = wire.toString(StandardCharsets.UTF_8);
        assertEquals(sent.size(), text.lines().count(), "один рядок на повідомлення");

        MessageReader reader = new MessageReader(new ByteArrayInputStream(wire.toByteArray()), codec);
        for (Message expected : sent) {
            Message actual = expected instanceof ClientMessage ? reader.readClientMessage() : reader.readServerMessage();
            assertEquals(expected, actual);
        }
        assertNull(reader.readServerMessage(), "кінець потоку");
    }

    @Test
    void acceptsCrLfBlankLinesAndLastLineWithoutNewline() throws IOException {
        MessageReader reader = new MessageReader(input(
                "{\"type\":\"command\",\"id\":1,\"command\":\"drives\"}\r\n\r\n"
                        + "{\"type\":\"command\",\"id\":2,\"command\":\"dir\"}"), codec);
        assertEquals(new CommandRequest(1, "drives"), reader.readClientMessage());
        assertEquals(new CommandRequest(2, "dir"), reader.readClientMessage());
        assertNull(reader.readClientMessage());
    }

    @Test
    void tooLongLineIsRejectedAndSkipped() throws IOException {
        MessageReader reader = new MessageReader(input("{\"type\":\"command\",\"id\":1,\"command\":\""
                + "x".repeat(200) + "\"}\n{\"type\":\"command\",\"id\":2,\"command\":\"dir\"}\n"), codec, 100);
        assertThrows(InvalidMessageException.class, reader::readClientMessage);
        assertEquals(new CommandRequest(2, "dir"), reader.readClientMessage(), "наступне повідомлення читається");
    }

    @Test
    void readerLimitCanBeRaisedAfterLogin() throws IOException {
        String line = "{\"type\":\"command\",\"id\":1,\"command\":\"" + "x".repeat(200) + "\"}\n";
        MessageReader reader = new MessageReader(input(line + line), codec);
        reader.limitLength(100);
        assertThrows(InvalidMessageException.class, reader::readClientMessage);
        reader.limitLength(Protocol.MAX_MESSAGE_LENGTH);
        assertEquals(1, reader.readClientMessage().id());
    }

    @Test
    void messageOverLimitIsNotWritten() throws IOException {
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        MessageWriter writer = new MessageWriter(wire, codec, 100);
        assertThrows(MessageTooLongException.class, () -> writer.write(new TextResponse(1, "x".repeat(200))));
        assertEquals(0, wire.size(), "обрізаного рядка не лишилося");
        writer.write(new TextResponse(2, "коротке"));
        assertEquals(1, wire.toString(StandardCharsets.UTF_8).lines().count());
    }

    @Test
    void concurrentWritesDoNotMixLines() throws Exception {
        ByteArrayOutputStream wire = new ByteArrayOutputStream();
        MessageWriter writer = new MessageWriter(wire, codec);
        int threads = 8;
        int perThread = 200;
        String payload = "рядок ".repeat(50);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        List<Future<?>> tasks = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            int base = t * perThread;
            tasks.add(pool.submit(() -> {
                for (int i = 0; i < perThread; i++) {
                    writer.write(new TextResponse(base + i + 1, payload));
                }
                return null;
            }));
        }
        for (Future<?> f : tasks) {
            f.get();
        }
        pool.shutdown();

        MessageReader reader = new MessageReader(new ByteArrayInputStream(wire.toByteArray()), codec);
        Set<Long> ids = new HashSet<>();
        ServerMessage m;
        while ((m = reader.readServerMessage()) != null) {
            assertEquals(payload, ((TextResponse) m).text());
            ids.add(m.requestId());
        }
        assertEquals(threads * perThread, ids.size());
    }
}
