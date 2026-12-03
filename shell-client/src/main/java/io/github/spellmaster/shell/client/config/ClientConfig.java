package io.github.spellmaster.shell.client.config;

import io.github.spellmaster.shell.common.protocol.Protocol;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.Properties;

/**
 * Налаштування клієнта з файлу client.properties (п. 1.8 розділу 1): адреса й порт сервера,
 * а також логін останнього входу, щоб не вводити його щоразу. Пароль у файл не записується.
 *
 * <pre>
 * host=localhost   # адреса сервера
 * port=7007        # порт сервера
 * login=admin      # логін останнього входу
 * </pre>
 *
 * @param host  адреса сервера
 * @param port  порт сервера
 * @param login логін останнього входу або порожній рядок
 */
public record ClientConfig(String host, int port, String login) {

    /** Назва файлу налаштувань за замовчуванням (у робочому каталозі клієнта). */
    public static final String DEFAULT_FILE = "client.properties";
    /** Адреса сервера за замовчуванням: сервер на тому самому комп'ютері. */
    public static final String DEFAULT_HOST = "localhost";

    public ClientConfig {
        Objects.requireNonNull(host, "host");
        login = login == null ? "" : login;
        if (host.isBlank()) {
            throw new IllegalArgumentException("Не задано адресу сервера");
        }
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("Порт має бути в межах 1…65535, а не " + port);
        }
    }

    /** Налаштування за замовчуванням. */
    public static ClientConfig defaults() {
        return new ClientConfig(DEFAULT_HOST, Protocol.DEFAULT_PORT, "");
    }

    /**
     * Читає налаштування. Якщо файлу немає, повертає значення за замовчуванням.
     *
     * @throws IllegalArgumentException якщо значення у файлі некоректні
     */
    public static ClientConfig load(Path file) throws IOException {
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
        return new ClientConfig(p.getProperty("host", DEFAULT_HOST).strip(), port,
                p.getProperty("login", "").strip());
    }

    /** Записує налаштування у файл. */
    public void save(Path file) throws IOException {
        Properties p = new Properties();
        p.setProperty("host", host);
        p.setProperty("port", String.valueOf(port));
        p.setProperty("login", login);
        Path dir = file.toAbsolutePath().getParent();
        if (dir != null) {
            Files.createDirectories(dir);
        }
        try (Writer out = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
            // Properties.store записав би кирилицю коментаря як \\uXXXX, тож коментар пишеться окремо
            String nl = System.lineSeparator();
            out.write("# Налаштування клієнта Shell" + nl
                    + "# host - адреса сервера, port - його порт, login - останній логін (пароль не зберігається)" + nl);
            p.store(out, null);
        }
    }

    /** Ті самі налаштування з іншою адресою, портом і логіном. */
    public ClientConfig with(String newHost, int newPort, String newLogin) {
        return new ClientConfig(newHost, newPort, newLogin);
    }
}
