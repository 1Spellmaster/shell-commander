package io.github.spellmaster.shell.common.protocol;

import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.DriveInfo;
import io.github.spellmaster.shell.common.model.DriveType;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.CancelRequest;
import io.github.spellmaster.shell.common.protocol.message.CommandRequest;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictDecision;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.ContinueRequest;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.LoginRequest;
import io.github.spellmaster.shell.common.protocol.message.LoginResponse;
import io.github.spellmaster.shell.common.protocol.message.Message;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;

import java.time.Instant;
import java.util.List;

/** Приклад кожного типу повідомлення протоколу для тестів. */
final class Samples {

    static final Instant TIME = Instant.parse("2026-11-15T09:30:15.123456700Z");

    static final FileInfo FILE = new FileInfo("звіт 2026.docx", "C:\\Документи\\звіт 2026.docx", false,
            1_048_576, TIME, false);
    static final FileInfo DIR = new FileInfo("Backup", "D:\\Backup", true, 0, TIME, true);

    private Samples() {
    }

    static List<Message> all() {
        return List.of(
                new LoginRequest(1, "admin", "секрет \"123\""),
                new CommandRequest(2, "copy \"C:\\Документи\\звіт 2026.docx\" \"D:\\Backup\""),
                new CommandRequest(3, "copy звіт.docx ..\\Backup", "C:\\Документи"),
                new CancelRequest(4, 3),
                new ConflictDecision(5, 3, ConflictAction.RENAME, true),
                new ContinueRequest(13, 3, true),
                new LoginResponse(1, "admin"),
                new DirectoryResponse(2, "C:\\Документи", "C:\\", List.of(FILE, DIR)),
                new DirectoryResponse(6, "D:\\", null, List.of()),
                new DirectoryResponse(14, "D:\\", null, List.of(DIR), true),
                new FailuresResponse(15, List.of(new Failure("C:\\pagefile.sys", "Немає доступу"))),
                new DrivesResponse(7, List.of(
                        new DriveInfo("C:\\", "System", DriveType.FIXED, "NTFS", 500_107_862_016L, 123_456_789_000L, true),
                        new DriveInfo("E:\\", "", DriveType.CD_ROM, "", 0, 0, false))),
                new ProgressResponse(3, "C:\\Документи\\звіт 2026.docx", 4, 10, 4_000_000, 10_000_000),
                new ConflictResponse(3, FILE, new FileInfo("звіт 2026.docx", "D:\\Backup\\звіт 2026.docx", false,
                        2048, TIME, false)),
                new FailureResponse(3, new Failure("C:\\Документи\\звіт 2026.docx",
                        "Немає доступу до «D:\\Backup\\звіт 2026.docx»")),
                new SearchResponse(8, List.of(FILE)),
                new OperationResponse(3, OperationType.COPY, OperationState.COMPLETED, 10,
                        List.of(new Failure("C:\\pagefile.sys", "Файл використовується іншим процесом")),
                        "Скопійовано 10 об’єктів"),
                new OperationResponse(8, OperationType.FIND, OperationState.CANCELLED, 1, null, null),
                new LogResponse(9, List.of(new LogEntry(15, TIME, "admin", OperationType.DELETE, "C:\\Temp\\old",
                        null, OperationState.COMPLETED, "Видалено 3 об’єкти"))),
                new BookmarksResponse(10, List.of(new Bookmark(1, "Проєкти", "D:\\Projects"))),
                new TextResponse(11, "Команди:\n  cd <шлях>\n  copy <джерело> <призначення>"),
                new ErrorResponse(12, ErrorCode.NOT_FOUND, "Каталог «Z:\\Nope» не знайдено"),
                new ErrorResponse(Protocol.NO_REQUEST, ErrorCode.BAD_MESSAGE, null)
        );
    }
}
