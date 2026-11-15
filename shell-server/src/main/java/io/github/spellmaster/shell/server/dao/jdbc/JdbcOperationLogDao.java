package io.github.spellmaster.shell.server.dao.jdbc;

import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.dao.LogRecord;
import io.github.spellmaster.shell.server.dao.OperationLogDao;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.db.SqlTime;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Реалізація {@link OperationLogDao} через JDBC (SQLite). */
public final class JdbcOperationLogDao implements OperationLogDao {

    private final Database db;

    public JdbcOperationLogDao(Database db) {
        this.db = db;
    }

    @Override
    public LogEntry add(long userId, LogRecord r) {
        String time = SqlTime.format(r.time());
        return db.transaction(c -> {
            long id;
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO operation_log (user_id, time, operation, source, target, result, details) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                ps.setLong(1, userId);
                ps.setString(2, time);
                ps.setString(3, r.operation().name());
                ps.setString(4, r.source());
                ps.setString(5, r.target());
                ps.setString(6, r.result().name());
                ps.setString(7, r.details());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    keys.next();
                    id = keys.getLong(1);
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT l.id, l.time, u.login, l.operation, l.source, l.target, l.result, l.details "
                            + "FROM operation_log l JOIN users u ON u.id = l.user_id WHERE l.id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return map(rs);
                }
            }
        });
    }

    @Override
    public List<LogEntry> find(long userId, LogFilter filter) {
        StringBuilder sql = new StringBuilder(
                "SELECT l.id, l.time, u.login, l.operation, l.source, l.target, l.result, l.details "
                        + "FROM operation_log l JOIN users u ON u.id = l.user_id WHERE l.user_id = ?");
        List<Object> params = new ArrayList<>();
        params.add(userId);
        if (filter.from() != null) {
            sql.append(" AND l.time >= ?");
            params.add(SqlTime.format(filter.from()));
        }
        if (filter.to() != null) {
            sql.append(" AND l.time < ?");
            params.add(SqlTime.format(filter.to()));
        }
        if (!filter.operations().isEmpty()) {
            sql.append(" AND l.operation IN (")
                    .append(filter.operations().stream().map(o -> "?").collect(Collectors.joining(", ")))
                    .append(')');
            filter.operations().stream().map(Enum::name).sorted().forEach(params::add);
        }
        sql.append(" ORDER BY l.time DESC, l.id DESC LIMIT ?");
        params.add(filter.limit());

        return db.execute(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql.toString())) {
                for (int i = 0; i < params.size(); i++) {
                    ps.setObject(i + 1, params.get(i));
                }
                try (ResultSet rs = ps.executeQuery()) {
                    List<LogEntry> result = new ArrayList<>();
                    while (rs.next()) {
                        result.add(map(rs));
                    }
                    return result;
                }
            }
        });
    }

    private static LogEntry map(ResultSet rs) throws SQLException {
        return new LogEntry(rs.getLong("id"), SqlTime.parse(rs.getString("time")), rs.getString("login"),
                OperationType.valueOf(rs.getString("operation")), rs.getString("source"), rs.getString("target"),
                OperationState.valueOf(rs.getString("result")), rs.getString("details"));
    }
}
