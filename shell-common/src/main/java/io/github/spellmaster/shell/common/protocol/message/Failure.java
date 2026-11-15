package io.github.spellmaster.shell.common.protocol.message;

import java.util.Objects;

/**
 * Об'єкт, який не вдалося обробити під час операції, і причина (НФВ-02).
 *
 * @param path   шлях об'єкта
 * @param reason зрозуміле користувачу пояснення
 */
public record Failure(String path, String reason) {

    public Failure {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(reason, "reason");
    }
}
