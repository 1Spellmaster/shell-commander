package io.github.spellmaster.shell.server.config;

import io.github.spellmaster.shell.common.protocol.Protocol;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Налаштування сервера з файлу server.properties (п. 1.8 розділу 1).
 *
 * <pre>
 * port=7007          # TCP-порт для підключення клієнтів
 * database=shell.db  # файл бази даних; відносний шлях — від каталогу файлу налаштувань
 * </pre>
 * Якщо файлу немає, використовуються значення за замовчуванням.
 *
 * @param port     порт сервера
 * @param database шлях до файлу бази даних
 */
public record ServerConfig(int port, Path database) {

    /** Назва файлу налаштувань за замовчуванням (у робочому каталозі сервера). */
    public static final String DEFAULT_FILE = "server.properties";
    /** Назва файлу бази даних за замовчуванням. */
    public static final String DEFAULT_DATABASE = "shell.db";

    public ServerConfig {
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Порт має бути в межах 1…65535, а не " + port);
        }
    }

    /**
     * Читає налаштування з файлу.
     *
     * @param file файл налаштувань; якщо його не існує — значення за замовчуванням відносно його каталогу
     * @throws IllegalArgumentException якщо значення некоректні
     */
    public static ServerConfig load(Path file) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        Properties p = new Properties();
        if (Files.isRegularFile(file)) {
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                p.load(in);
            }
        }
        String portText = p.getProperty("port", String.valueOf(Protocol.DEFAULT_PORT)).strip();
        int port;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Некоректний порт «" + portText + "» у файлі " + file);
        }
        Path database = Path.of(p.getProperty("database", DEFAULT_DATABASE).strip());
        if (!database.isAbsolute()) {
            database = dir.resolve(database);
        }
        return new ServerConfig(port, database.normalize());
    }
}
