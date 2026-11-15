package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.server.dao.LogFilter;
import io.github.spellmaster.shell.server.fs.FileSystemService;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * Контекст інтерпретації (шаблон Interpreter): глобальні для команди відомості й служби —
 * номер запиту, поточний каталог активної панелі, файлова система, закладки й журнал користувача,
 * файлові операції та надсилання відповідей клієнту.
 */
public interface Context {

    /** Номер запиту, у відповідь на який надсилаються повідомлення. */
    long requestId();

    /** Поточний каталог активної панелі клієнта. */
    Optional<Path> currentDirectory();

    /**
     * Перетворює текст шляху на повний: відносні шляхи розв'язуються відносно поточного каталогу,
     * {@code C:} означає корінь диска.
     */
    Path resolve(String text) throws CommandException;

    FileSystemService fileSystem();

    FileOperations operations();

    /** Часовий пояс, у якому користувач задає дати. */
    ZoneId zone();

    List<Bookmark> bookmarks();

    Optional<Bookmark> bookmark(String name);

    Bookmark addBookmark(String name, Path path) throws CommandException;

    boolean deleteBookmark(long id);

    List<LogEntry> log(LogFilter filter);

    /** Надсилає повідомлення клієнту. */
    void reply(ServerMessage message) throws CommandException;
}
