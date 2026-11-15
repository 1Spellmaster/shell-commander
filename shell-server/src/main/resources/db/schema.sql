-- Схема бази даних сервера Shell, версія 1.
-- Виконується під час першого запуску сервера, коли файл shell.db ще не містить таблиць.
-- Час зберігається в UTC у форматі 'YYYY-MM-DD HH:MM:SS.SSS' (його розуміють функції дат SQLite).
-- Стовпці *_key містять значення в нижньому регістрі: вбудоване порівняння NOCASE у SQLite
-- не враховує регістр лише латинських літер, а логіни й назви закладок можуть бути кирилицею.

-- Облікові записи користувачів. Пароль зберігається лише як хеш PBKDF2 із сіллю (НФВ-03).
CREATE TABLE users (
    id            INTEGER PRIMARY KEY AUTOINCREMENT,
    login         TEXT    NOT NULL,
    login_key     TEXT    NOT NULL UNIQUE,
    password_hash TEXT    NOT NULL,
    salt          TEXT    NOT NULL,
    iterations    INTEGER NOT NULL CHECK (iterations > 0),
    created_at    TEXT    NOT NULL
);

-- Закладки на каталоги (ФВ-15); назва закладки унікальна в межах користувача.
CREATE TABLE bookmarks (
    id       INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id  INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name     TEXT    NOT NULL,
    name_key TEXT    NOT NULL,
    path     TEXT    NOT NULL,
    UNIQUE (user_id, name_key)
);

-- Журнал виконаних операцій (ФВ-14).
CREATE TABLE operation_log (
    id        INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id   INTEGER NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    time      TEXT    NOT NULL,
    operation TEXT    NOT NULL CHECK (operation IN ('COPY', 'MOVE', 'RENAME', 'DELETE', 'MKDIR', 'FIND')),
    source    TEXT,
    target    TEXT,
    result    TEXT    NOT NULL CHECK (result IN ('COMPLETED', 'FAILED', 'CANCELLED')),
    details   TEXT
);

-- Перегляд журналу: записи користувача за період, від найновіших.
CREATE INDEX idx_operation_log_user_time ON operation_log (user_id, time);
