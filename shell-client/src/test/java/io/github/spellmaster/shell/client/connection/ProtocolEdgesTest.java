package io.github.spellmaster.shell.client.connection;

import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.common.protocol.MessageReader;
import io.github.spellmaster.shell.common.protocol.MessageWriter;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Випадки, яких справжній сервер сам не створить: тестовий сервер відповідає так, як потрібно тесту. */
@Timeout(30)
class ProtocolEdgesTest {

    private final ServerSocket listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
    private final Connection connection = new Connection(Runnable::run);
    private final ConnectionTest.Events events = new ConnectionTest.Events();
    private final BlockingQueue<ServerMessage> notices = new LinkedBlockingQueue<>();
    private Socket peer;
    private MessageReader fromClient;
    private OutputStream toClient;

    ProtocolEdgesTest() throws IOException {
        connection.addListener(events);
        connection.addListener(new ConnectionListener() {
            @Override
            public void notice(ServerMessage message) {
                notices.add(message);
            }
        });
    }

    @AfterEach
    void tearDown() throws IOException {
        connection.close();
        listener.close();
        if (peer != null) {
            peer.close();
        }
    }

    @Test
    void directoryPartsArriveUntilLastOne() throws Exception {
        ConnectionTest.Recorder recorder = new ConnectionTest.Recorder();
        long id = signedIn().send("dir", "D:\\", recorder);
        send(part(id, true, "a"), part(id, true, "b"), part(id, false, "c"), part(id, false, "зайве"));

        assertEquals(List.of("a", "b", "c"), List.of(name(recorder.next()), name(recorder.next()), name(recorder.next())));
        assertNull(recorder.messages.poll(300, TimeUnit.MILLISECONDS), "після останньої частини запит завершено");
    }

    @Test
    void garbageFromServerIsSkipped() throws Exception {
        ConnectionTest.Recorder help = new ConnectionTest.Recorder();
        long id = signedIn().send("help", null, help);
        sendRaw("це не JSON");
        send(new TextResponse(id, "довідка"));

        assertEquals("довідка", assertInstanceOf(TextResponse.class, help.next()).text());
    }

    @Test
    void messageWithoutRequestGoesToListeners() throws Exception {
        signedIn();
        send(new ErrorResponse(Protocol.NO_REQUEST, ErrorCode.BAD_MESSAGE, "Некоректне повідомлення"));

        assertEquals(ErrorCode.BAD_MESSAGE,
                assertInstanceOf(ErrorResponse.class, notices.poll(5, TimeUnit.SECONDS)).code());
    }

    @Test
    void serverClosingDuringLoginFailsLogin() throws Exception {
        connection.connect("127.0.0.1", listener.getLocalPort());
        accept();
        Thread closer = new Thread(() -> {
            try {
                fromClient.readClientMessage();
                peer.close();
            } catch (IOException ignored) {
                // тест перевірить результат входу
            }
        });
        closer.start();

        ConnectionException e = assertThrows(ConnectionException.class,
                () -> connection.login("admin", "secret1".toCharArray()));

        assertEquals("Сервер закрив з'єднання", e.getMessage());
        assertEquals(ConnectionStatus.DISCONNECTED, connection.status());
    }

    private Connection signedIn() throws Exception {
        connection.connect("127.0.0.1", listener.getLocalPort());
        accept();
        Thread server = new Thread(() -> {
            try {
                ClientMessage login = fromClient.readClientMessage();
                send(new LoginResponse(login.id(), "admin"));
            } catch (IOException ignored) {
                // тест побачить, що вхід не вдався
            }
        });
        server.start();
        connection.login("admin", "secret1".toCharArray());
        return connection;
    }

    private void accept() throws IOException {
        peer = listener.accept();
        fromClient = new MessageReader(peer.getInputStream(), new JsonCodec());
        toClient = peer.getOutputStream();
    }

    private void send(ServerMessage... messages) throws IOException {
        MessageWriter writer = new MessageWriter(toClient, new JsonCodec());
        for (ServerMessage m : messages) {
            writer.write(m);
        }
    }

    private void sendRaw(String line) throws IOException {
        toClient.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        toClient.flush();
    }

    private static DirectoryResponse part(long id, boolean more, String name) {
        return new DirectoryResponse(id, "D:\\", null,
                List.of(new FileInfo(name, "D:\\" + name, false, 1, Instant.EPOCH, false)), more);
    }

    private static String name(ServerMessage message) {
        return assertInstanceOf(DirectoryResponse.class, message).entries().getFirst().name();
    }
}
