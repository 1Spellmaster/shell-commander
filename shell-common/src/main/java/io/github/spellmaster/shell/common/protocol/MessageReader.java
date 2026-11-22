package io.github.spellmaster.shell.common.protocol;

import io.github.spellmaster.shell.common.protocol.message.ClientMessage;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;

/**
 * Читає повідомлення з потоку з'єднання: один рядок JSON — одне повідомлення.
 * Порожні рядки пропускаються, завершення {@code \r\n} допускається.
 * Читати повідомлення має один потік виконання.
 */
public final class MessageReader implements Closeable {

    private final Reader in;
    private final JsonCodec codec;
    private int maxLength;

    public MessageReader(InputStream in, JsonCodec codec) {
        this(in, codec, Protocol.MAX_MESSAGE_LENGTH);
    }

    MessageReader(InputStream in, JsonCodec codec, int maxLength) {
        this.in = new BufferedReader(new InputStreamReader(in, Protocol.CHARSET));
        this.codec = codec;
        this.maxLength = maxLength;
    }

    /**
     * Змінює межу довжини наступних повідомлень. Сервер тримає її малою, доки клієнт не ввійде:
     * інакше кілька з'єднань без пароля зайняли б усю пам'ять недописаними рядками.
     */
    public void limitLength(int maxLength) {
        this.maxLength = Math.min(maxLength, Protocol.MAX_MESSAGE_LENGTH);
    }

    /**
     * Наступне повідомлення від клієнта (використовує сервер).
     *
     * @return повідомлення або {@code null}, якщо з'єднання закрито
     * @throws InvalidMessageException якщо повідомлення порушує протокол
     */
    public ClientMessage readClientMessage() throws IOException {
        String line = nextLine();
        return line == null ? null : codec.decodeClient(line);
    }

    /**
     * Наступне повідомлення від сервера (використовує клієнт).
     *
     * @return повідомлення або {@code null}, якщо з'єднання закрито
     * @throws InvalidMessageException якщо повідомлення порушує протокол
     */
    public ServerMessage readServerMessage() throws IOException {
        String line = nextLine();
        return line == null ? null : codec.decodeServer(line);
    }

    private String nextLine() throws IOException {
        String line;
        do {
            line = readLine();
        } while (line != null && line.isBlank());
        return line;
    }

    private String readLine() throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\n') {
                return stripCr(sb);
            }
            if (sb.length() >= maxLength) {
                // пропустити решту рядка, щоб наступне повідомлення читалося з його початку
                while (c != -1 && c != '\n') {
                    c = in.read();
                }
                throw new InvalidMessageException("Повідомлення довше за " + maxLength + " символів");
            }
            sb.append((char) c);
        }
        return sb.isEmpty() ? null : stripCr(sb);  // останній рядок без \n перед закриттям з'єднання
    }

    private static String stripCr(StringBuilder sb) {
        int n = sb.length();
        return n > 0 && sb.charAt(n - 1) == '\r' ? sb.substring(0, n - 1) : sb.toString();
    }

    @Override
    public void close() throws IOException {
        in.close();
    }
}
