package io.github.spellmaster.shell.server.dao;

import io.github.spellmaster.shell.common.model.LogEntry;

import java.util.List;

/** Доступ до журналу операцій (таблиця {@code operation_log}). */
public interface OperationLogDao {

    /** Додає запис про операцію користувача. */
    LogEntry add(long userId, LogRecord record);

    /** Записи користувача, що відповідають умовам, від найновішого до найстарішого. */
    List<LogEntry> find(long userId, LogFilter filter);
}
