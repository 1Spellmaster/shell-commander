package io.github.spellmaster.shell.server.db;

import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * База даних сервера — файл SQLite (shell.db).
 *
 * <p>Під час відкриття файл створюється, якщо його немає, а порожня база отримує таблиці
 * зі сценарію {@code /db/schema.sql}. Версія схеми зберігається в {@code PRAGMA user_version}.
 * Кожна операція DAO працює з окремим з'єднанням, тому об'єкт можна використовувати
 * з кількох потоків (по потоку на кожного клієнта).
 */
public final class Database {

    /** Версія схеми, яку створює й підтримує цей сервер. */
    public static final int SCHEMA_VERSION = 1;

    private static final String SCHEMA_RESOURCE = "/db/schema.sql";
    private static final int BUSY_TIMEOUT_MS = 5_000;

    private final Path file;
    private final String url;
    private final SQLiteConfig config;

    private Database(Path file) {
        this.file = file.toAbsolutePath().normalize();
        this.url = "jdbc:sqlite:" + this.file;
        this.config = new SQLiteConfig();
        config.enforceForeignKeys(true);
        config.setBusyTimeout(BUSY_TIMEOUT_MS);
    }

    /**
     * Відкриває базу даних, за потреби створюючи файл і таблиці.
     *
     * @throws DataAccessException якщо файл недоступний або створений новішою версією сервера
     */
    public static Database open(Path file) {
        Objects.requireNonNull(file, "file");
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
        } catch (IOException e) {
            throw new DataAccessException("Не вдалося створити каталог для бази даних " + file, e);
        }
        Database db = new Database(file);
        db.initialize();
        return db;
    }

    /** Шлях до файлу бази даних. */
    public Path file() {
        return file;
    }

    /** Нове з'єднання з увімкненою перевіркою зовнішніх ключів; закривати після використання. */
    public Connection connect() throws SQLException {
        return config.createConnection(url);
    }

    /** Виконує дію з окремим з'єднанням у режимі автофіксації. */
    public <T> T execute(SqlWork<T> work) {
        try (Connection c = connect()) {
            return work.run(c);
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    /** Виконує дію в одній транзакції: усе або нічого. */
    public <T> T transaction(SqlWork<T> work) {
        try (Connection c = connect()) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw translate(e);
        }
    }

    /** Поточна версія схеми у файлі. */
    public int schemaVersion() {
        return execute(Database::readVersion);
    }

    private void initialize() {
        transaction(c -> {
            int version = readVersion(c);
            if (version > SCHEMA_VERSION) {
                throw new DataAccessException("Базу даних " + file + " створено новішою версією сервера (схема "
                        + version + ", підтримується до " + SCHEMA_VERSION + ")");
            }
            if (version == 0) {
                try (Statement st = c.createStatement()) {
                    for (String sql : statements(loadSchema())) {
                        st.executeUpdate(sql);
                    }
                    st.executeUpdate("PRAGMA user_version = " + SCHEMA_VERSION);
                }
            }
            return null;
        });
    }

    private static int readVersion(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("PRAGMA user_version")) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    private static String loadSchema() {
        try (InputStream in = Database.class.getResourceAsStream(SCHEMA_RESOURCE)) {
            if (in == null) {
                throw new DataAccessException("Не знайдено сценарій схеми " + SCHEMA_RESOURCE);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Ділить сценарій SQL на окремі інструкції; рядки-коментарі {@code --} пропускаються. */
    static List<String> statements(String script) {
        StringBuilder clean = new StringBuilder();
        for (String line : script.split("\\R")) {
            if (!line.strip().startsWith("--")) {
                clean.append(line).append('\n');
            }
        }
        List<String> result = new ArrayList<>();
        for (String part : clean.toString().split(";")) {
            if (!part.isBlank()) {
                result.add(part.strip());
            }
        }
        return result;
    }

    /** Перетворює {@link SQLException} на виняток рівня доступу до даних. */
    static DataAccessException translate(SQLException e) {
        if (e instanceof SQLiteException se && (se.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE
                || se.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_PRIMARYKEY)) {
            return new DuplicateKeyException("Запис із таким значенням уже існує", e);
        }
        return new DataAccessException("Помилка бази даних: " + e.getMessage(), e);
    }

    /** Дія над з'єднанням, що може кинути {@link SQLException}. */
    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }
}
