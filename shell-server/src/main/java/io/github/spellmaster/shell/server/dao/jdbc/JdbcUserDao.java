package io.github.spellmaster.shell.server.dao.jdbc;

import io.github.spellmaster.shell.server.dao.User;
import io.github.spellmaster.shell.server.dao.UserDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.db.SqlTime;
import io.github.spellmaster.shell.server.util.TextKeys;
import io.github.spellmaster.shell.server.security.PasswordHash;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Реалізація {@link UserDao} через JDBC (SQLite). */
public final class JdbcUserDao implements UserDao {

    private static final String COLUMNS = "id, login, password_hash, salt, iterations, created_at";

    private final Database db;
    private final Clock clock;

    public JdbcUserDao(Database db) {
        this(db, Clock.systemUTC());
    }

    public JdbcUserDao(Database db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @Override
    public User create(String login, PasswordHash password) {
        Instant now = clock.instant();
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO users (login, login_key, password_hash, salt, iterations, created_at) "
                            + "VALUES (?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, login);
                ps.setString(2, TextKeys.key(login));
                ps.setString(3, password.hash());
                ps.setString(4, password.salt());
                ps.setInt(5, password.iterations());
                ps.setString(6, SqlTime.format(now));
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new User(keys.getLong(1), login, password, SqlTime.parse(SqlTime.format(now)));
                }
            }
        });
    }

    @Override
    public Optional<User> findByLogin(String login) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM users WHERE login_key = ?")) {
                ps.setString(1, TextKeys.key(login));
                return one(ps);
            }
        });
    }

    @Override
    public Optional<User> findById(long id) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM users WHERE id = ?")) {
                ps.setLong(1, id);
                return one(ps);
            }
        });
    }

    @Override
    public List<User> findAll() {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLUMNS + " FROM users");
                 ResultSet rs = ps.executeQuery()) {
                List<User> users = new ArrayList<>();
                while (rs.next()) {
                    users.add(map(rs));
                }
                users.sort(TextKeys.alphabetical(User::login));
                return users;
            }
        });
    }

    @Override
    public boolean updatePassword(long id, PasswordHash password) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET password_hash = ?, salt = ?, iterations = ? WHERE id = ?")) {
                ps.setString(1, password.hash());
                ps.setString(2, password.salt());
                ps.setInt(3, password.iterations());
                ps.setLong(4, id);
                return ps.executeUpdate() == 1;
            }
        });
    }

    @Override
    public boolean delete(long id) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM users WHERE id = ?")) {
                ps.setLong(1, id);
                return ps.executeUpdate() == 1;
            }
        });
    }

    @Override
    public int count() {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM users");
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        });
    }

    private static Optional<User> one(PreparedStatement ps) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(map(rs)) : Optional.empty();
        }
    }

    private static User map(ResultSet rs) throws SQLException {
        return new User(rs.getLong("id"), rs.getString("login"),
                new PasswordHash(rs.getString("password_hash"), rs.getString("salt"), rs.getInt("iterations")),
                SqlTime.parse(rs.getString("created_at")));
    }
}
