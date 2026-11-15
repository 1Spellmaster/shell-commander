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
 */
public final class MessageWriter implements Closeable {

    private final Writer out;
    private final JsonCodec codec;

    public MessageWriter(OutputStream out, JsonCodec codec) {
        this.out = new BufferedWriter(new OutputStreamWriter(out, Protocol.CHARSET));
        this.codec = codec;
    }

    /** Надсилає повідомлення. */
    public synchronized void write(Message message) throws IOException {
        out.write(codec.encode(message));
        out.write('\n');
        out.flush();
    }

    @Override
    public synchronized void close() throws IOException {
        out.close();
    }
}
