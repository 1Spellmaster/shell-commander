package io.github.spellmaster.shell.server.net;

import io.github.spellmaster.shell.common.protocol.JsonCodec;
import io.github.spellmaster.shell.common.protocol.MessageReader;
import io.github.spellmaster.shell.common.protocol.MessageWriter;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;

/** Простий клієнт протоколу для тестів сервера: справжній сокет, тайм-аут читання 15 с. */
public final class TestClient implements AutoCloseable {

    private final Socket socket;
    private final MessageReader reader;
    private final MessageWriter writer;
    private long nextId = 1;

    public TestClient(int port) throws IOException {
        socket = new Socket(InetAddress.getLoopbackAddress(), port);
        socket.setSoTimeout(15_000);
        JsonCodec codec = new JsonCodec();
        reader = new MessageReader(socket.getInputStream(), codec);
        writer = new MessageWriter(socket.getOutputStream(), codec);
    }

    public long nextId() {
        return nextId++;
    }

    public void send(ClientMessage message) throws IOException {
        writer.write(message);
    }

    /** Надсилає довільний рядок (для перевірки некоректних повідомлень). */
    public void sendRaw(String line) throws IOException {
        OutputStream out = socket.getOutputStream();
        out.write((line + "\n").getBytes(Protocol.CHARSET));
        out.flush();
    }

    /** Наступне повідомлення сервера або {@code null}, якщо сервер закрив з'єднання. */
    public ServerMessage receive() throws IOException {
        return reader.readServerMessage();
    }

    public ServerMessage login(String login, String password) throws IOException {
        send(new LoginRequest(nextId(), login, password));
        return receive();
    }

    /** Раптовий розрив (RST): так з'єднання зникає, коли процес клієнта вбито. */
    public void abort() throws IOException {
        socket.setSoLinger(true, 0);
        socket.close();
    }

    @Override
    public void close() throws IOException {
        socket.close();
    }
}
