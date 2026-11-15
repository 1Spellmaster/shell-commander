package io.github.spellmaster.shell.server.dao.jdbc;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.server.dao.BookmarkDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.util.TextKeys;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Реалізація {@link BookmarkDao} через JDBC (SQLite). */
public final class JdbcBookmarkDao implements BookmarkDao {

    private final Database db;

    public JdbcBookmarkDao(Database db) {
        this.db = db;
    }

    @Override
    public List<Bookmark> findByUser(long userId) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, name, path FROM bookmarks WHERE user_id = ?")) {
                ps.setLong(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    List<Bookmark> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(map(rs));
                    }
                    result.sort(TextKeys.alphabetical(Bookmark::name));
                    return result;
                }
            }
        });
    }

    @Override
    public Optional<Bookmark> findByName(long userId, String name) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, name, path FROM bookmarks WHERE user_id = ? AND name_key = ?")) {
                ps.setLong(1, userId);
                ps.setString(2, TextKeys.key(name));
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(map(rs)) : Optional.empty();
                }
            }
        });
    }

    @Override
    public Bookmark add(long userId, String name, String path) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO bookmarks (user_id, name, name_key, path) VALUES (?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, userId);
                ps.setString(2, name);
                ps.setString(3, TextKeys.key(name));
                ps.setString(4, path);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    return new Bookmark(keys.getLong(1), name, path);
                }
            }
        });
    }

    @Override
    public boolean delete(long userId, long bookmarkId) {
        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM bookmarks WHERE id = ? AND user_id = ?")) {
                ps.setLong(1, bookmarkId);
                ps.setLong(2, userId);
                return ps.executeUpdate() == 1;
            }
        });
    }

    private static Bookmark map(ResultSet rs) throws SQLException {
        return new Bookmark(rs.getLong("id"), rs.getString("name"), rs.getString("path"));
    }
}
