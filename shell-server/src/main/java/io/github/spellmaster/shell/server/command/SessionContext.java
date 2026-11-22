package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.BookmarkDao;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.dao.OperationLogDao;
import io.github.spellmaster.shell.server.db.DuplicateKeyException;
import io.github.spellmaster.shell.server.fs.FileSystemService;
import io.github.spellmaster.shell.server.fs.FsException;
import io.github.spellmaster.shell.server.interpreter.CommandException;
import io.github.spellmaster.shell.server.interpreter.Context;
import io.github.spellmaster.shell.server.interpreter.FileOperations;
import io.github.spellmaster.shell.server.net.Session;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Контекст виконання однієї команди в сеансі користувача. */
final class SessionContext implements Context {

    private static final Pattern DRIVE_ONLY = Pattern.compile("[A-Za-z]:");

    private final Session session;
    private final long requestId;
    private final Path currentDirectory;
    private final FileSystemService fileSystem;
    private final BookmarkDao bookmarks;
    private final OperationLogDao log;
    private final FileOperations operations;

    /**
     * @throws CommandException якщо поточний каталог задано некоректно
     */
    SessionContext(Session session, long requestId, String currentDirectory, FileSystemService fileSystem,
                   BookmarkDao bookmarks, OperationLogDao log, FileOperations operations) throws CommandException {
        this.session = session;
        this.requestId = requestId;
        this.fileSystem = fileSystem;
        this.bookmarks = bookmarks;
        this.log = log;
        this.operations = operations;
        try {
            this.currentDirectory = currentDirectory == null || currentDirectory.isBlank()
                    ? null : fileSystem.path(currentDirectory);
        } catch (FsException e) {
            throw new CommandException(ErrorCode.INVALID_ARGUMENT, "Поточний каталог: " + e.getMessage());
        }
    }

    @Override
    public long requestId() {
        return requestId;
    }

    @Override
    public Optional<Path> currentDirectory() {
        return Optional.ofNullable(currentDirectory);
    }

    @Override
    public Path resolve(String text) throws CommandException {
        if (text.isBlank()) {
            // інакше порожні лапки означали б поточний каталог: del "" видалила б його весь
            throw new CommandException(ErrorCode.INVALID_ARGUMENT, "Шлях не задано");
        }
        String t = text;  // без strip: пробіли на краях — частина імені, без них це інший об'єкт
        if (DRIVE_ONLY.matcher(t).matches()) {
            t = t + "\\";  // «D:» — корінь диска
        }
        Path p;
        try {
            p = Path.of(t);
        } catch (InvalidPathException e) {
            throw new CommandException(ErrorCode.INVALID_ARGUMENT, "Некоректний шлях «" + text + "»");
        }
        if (!p.isAbsolute()) {
            if (currentDirectory == null) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                        "Шлях «" + t + "» має бути повним: поточний каталог не задано");
            }
            if (t.startsWith("\\") || t.startsWith("/")) {
                p = currentDirectory.getRoot().resolve(t.substring(1));  // «\Windows» — від кореня поточного диска
            } else if (p.getRoot() != null) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT, "Шлях «" + t + "» має бути повним");
            } else {
                p = currentDirectory.resolve(p);
            }
        }
        try {
            return fileSystem.path(p.toString());
        } catch (FsException e) {
            throw new CommandException(e.code(), e.getMessage());
        }
    }

    @Override
    public FileSystemService fileSystem() {
        return fileSystem;
    }

    @Override
    public FileOperations operations() {
        return operations;
    }

    @Override
    public ZoneId zone() {
        return ZoneId.systemDefault();
    }

    @Override
    public List<Bookmark> bookmarks() {
        return bookmarks.findByUser(session.user().id());
    }

    @Override
    public Optional<Bookmark> bookmark(String name) {
        return bookmarks.findByName(session.user().id(), name);
    }

    @Override
    public Bookmark addBookmark(String name, Path path) throws CommandException {
        try {
            return bookmarks.add(session.user().id(), name, path.toString());
        } catch (DuplicateKeyException e) {
            throw new CommandException(ErrorCode.ALREADY_EXISTS, "Закладка «" + name + "» уже існує");
        }
    }

    @Override
    public boolean deleteBookmark(long id) {
        return bookmarks.delete(session.user().id(), id);
    }

    @Override
    public List<LogEntry> log(LogFilter filter) {
        return log.find(session.user().id(), filter);
    }

    @Override
    public void reply(ServerMessage message) {
        try {
            session.send(message);
        } catch (IOException e) {
            throw new UncheckedIOException(e);  // з'єднання розірвано — обробку буде завершено
        }
    }
}
