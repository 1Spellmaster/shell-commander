package io.github.spellmaster.shell.common.protocol;

import io.github.spellmaster.shell.common.protocol.message.Message;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;

/**
 * Записує повідомлення в потік з'єднання: рядок JSON і символ {@code \n}, після чого потік скидається.
 * Метод {@link #write(Message)} синхронізований, тому повідомлення з різних потоків виконання
 * (наприклад, хід кількох операцій на сервері) не перемішуються всередині рядка.
 * Повідомлення, яке отримувач не прочитав би через межу довжини, не записується.
 */
public final class MessageWriter implements Closeable {

    private final Writer out;
    private final JsonCodec codec;
    private final int maxLength;

    public MessageWriter(OutputStream out, JsonCodec codec) {
        this(out, codec, Protocol.MAX_MESSAGE_LENGTH);
    }

    MessageWriter(OutputStream out, JsonCodec codec, int maxLength) {
        this.out = new BufferedWriter(new OutputStreamWriter(out, Protocol.CHARSET));
        this.codec = codec;
        this.maxLength = maxLength;
    }

    /**
     * Надсилає повідомлення.
     *
     * @throws MessageTooLongException якщо воно довше за межу протоколу; у потік нічого не записано
     */
    public void write(Message message) throws IOException {
        String line = codec.encode(message);
        if (line.length() > maxLength) {
            throw new MessageTooLongException("Повідомлення має " + line.length() + " символів, межа " + maxLength);
        }
        send(line);
    }

    private synchronized void send(String line) throws IOException {
        out.write(line);
        out.write('\n');
        out.flush();
    }

    @Override
    public synchronized void close() throws IOException {
        out.close();
    }
}
