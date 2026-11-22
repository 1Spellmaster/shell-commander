package io.github.spellmaster.shell.server.net;

import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Duration;

/**
 * Потік відповідей, який знає, чи застряг запис. Якщо клієнт перестав читати, запис у сокет чекає
 * без межі часу (тайм-ауту запису сокет не має), а разом із ним — операція й усі відповіді сеансу.
 */
final class WatchedOutput extends FilterOutputStream {

    private volatile long startedAt;
    private volatile boolean writing;

    WatchedOutput(OutputStream out) {
        super(out);
    }

    @Override
    public void write(int b) throws IOException {
        write(new byte[]{(byte) b}, 0, 1);
    }

    @Override
    public void write(byte[] bytes, int offset, int length) throws IOException {
        startedAt = System.nanoTime();
        writing = true;
        try {
            out.write(bytes, offset, length);
        } finally {
            writing = false;
        }
    }

    /** Чи триває один запис довше за вказаний час. */
    boolean stuckFor(Duration time) {
        return writing && System.nanoTime() - startedAt > time.toNanos();
    }
}
