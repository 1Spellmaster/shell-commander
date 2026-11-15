package io.github.spellmaster.shell.server.db;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseTest {

    @TempDir
    Path dir;

    private static List<String> objects(Database db, String type) {
        return db.execute(c -> {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT name FROM sqlite_master WHERE type = '" + type
                         + "' AND name NOT LIKE 'sqlite_%' ORDER BY name")) {
                List<String> names = new ArrayList<>();
                while (rs.next()) {
                    names.add(rs.getString(1));
                }
                return names;
            }
        });
    }

    @Test
    void createsFileAndSchemaOnFirstOpen() {
        Path file = dir.resolve("дані").resolve("shell.db");
        Database db = Database.open(file);
        assertTrue(Files.isRegularFile(file));
        assertEquals(List.of("bookmarks", "operation_log", "users"), objects(db, "table"));
        assertEquals(List.of("idx_operation_log_user_time"), objects(db, "index"));
        assertEquals(Database.SCHEMA_VERSION, db.schemaVersion());
    }

    @Test
    void reopeningKeepsData() {
        Path file = dir.resolve("shell.db");
        Database first = Database.open(file);
        first.execute(c -> c.createStatement().executeUpdate(
                "INSERT INTO users (login, login_key, password_hash, salt, iterations, created_at) "
                        + "VALUES ('admin', 'admin', 'h', 's', 1, '2026-11-15 10:00:00.000')"));
        Database second = Database.open(file);
        assertEquals(1, (int) second.execute(c -> {
            try (ResultSet rs = c.createStatement().executeQuery("SELECT COUNT(*) FROM users")) {
                rs.next();
                return rs.getInt(1);
            }
        }));
    }

    @Test
    void foreignKeysAreEnforced() {
        Database db = Database.open(dir.resolve("shell.db"));
        DataAccessException e = assertThrows(DataAccessException.class, () -> db.execute(c ->
                c.createStatement().executeUpdate("INSERT INTO bookmarks (user_id, name, name_key, path) VALUES (42, 'x', 'x', 'C:\\')")));
        assertTrue(e.getMessage().contains("FOREIGN KEY"), e.getMessage());
    }

    @Test
    void checkConstraintRejectsUnknownOperation() {
        Database db = Database.open(dir.resolve("shell.db"));
        db.execute(c -> c.createStatement().executeUpdate(
                "INSERT INTO users (login, login_key, password_hash, salt, iterations, created_at) "
                        + "VALUES ('admin', 'admin', 'h', 's', 1, '2026-11-15 10:00:00.000')"));
        assertThrows(DataAccessException.class, () -> db.execute(c -> c.createStatement().executeUpdate(
                "INSERT INTO operation_log (user_id, time, operation, result) "
                        + "VALUES (1, '2026-11-15 10:00:00.000', 'FORMAT', 'COMPLETED')")));
    }

    @Test
    void refusesDatabaseFromNewerServer() throws Exception {
        Path file = dir.resolve("shell.db");
        Database db = Database.open(file);
        try (Connection c = db.connect(); Statement st = c.createStatement()) {
            st.executeUpdate("PRAGMA user_version = " + (Database.SCHEMA_VERSION + 1));
        }
        DataAccessException e = assertThrows(DataAccessException.class, () -> Database.open(file));
        assertTrue(e.getMessage().contains("новішою версією"), e.getMessage());
    }

    @Test
    void transactionRollsBackOnError() {
        Database db = Database.open(dir.resolve("shell.db"));
        assertThrows(DuplicateKeyException.class, () -> db.transaction(c -> {
            Statement st = c.createStatement();
            st.executeUpdate("INSERT INTO users (login, login_key, password_hash, salt, iterations, created_at) "
                    + "VALUES ('Марія', 'марія', 'h', 's', 1, '2026-11-15 10:00:00.000')");
            st.executeUpdate("INSERT INTO users (login, login_key, password_hash, salt, iterations, created_at) "
                    + "VALUES ('МАРІЯ', 'марія', 'h', 's', 1, '2026-11-15 10:00:00.000')");  // той самий ключ логіна
            return null;
        }));
        assertEquals(List.of(), objects(db, "view"));
        assertEquals(0, (int) db.execute(c -> {
            try (ResultSet rs = c.createStatement().executeQuery("SELECT COUNT(*) FROM users")) {
                rs.next();
                return rs.getInt(1);
            }
        }));
    }

    @Test
    void splitsScriptIntoStatements() {
        assertEquals(List.of("CREATE TABLE a (x)", "CREATE INDEX i ON a (x)"),
                Database.statements("-- коментар\nCREATE TABLE a (x);\n\n  -- ще\nCREATE INDEX i ON a (x);\n"));
    }

    @Test
    void sqlTimeIsSortableAndRoundTrips() {
        Instant t = Instant.parse("2026-11-15T09:30:15.123456Z");
        assertEquals("2026-11-15 09:30:15.123", SqlTime.format(t));
        assertEquals(Instant.parse("2026-11-15T09:30:15.123Z"), SqlTime.parse(SqlTime.format(t)));
        assertTrue(SqlTime.format(Instant.parse("2026-11-15T09:30:15Z"))
                .compareTo(SqlTime.format(Instant.parse("2026-11-15T09:30:15.001Z"))) < 0);
    }
}
