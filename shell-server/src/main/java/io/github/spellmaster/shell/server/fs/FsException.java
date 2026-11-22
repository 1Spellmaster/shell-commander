package io.github.spellmaster.shell.server.fs;

import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.NoSuchFileException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Помилка роботи з файловою системою: код для клієнта й зрозуміле користувачу пояснення (НФВ-02).
 */
public class FsException extends Exception {

    // Для цих помилок Java не має окремих винятків, лише текст системи її мовою (англ., укр., рос.).
    private static final Pattern NO_SPACE = Pattern.compile(
            "not enough space|disk is full|no space left|недостатньо (вільного )?місця|бракує місця"
                    + "|недостаточно (свободного )?места",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern IN_USE = Pattern.compile(
            "used by another process|another process has locked|іншим процесом|інший процес"
                    + "|другим процессом|другой процесс",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final ErrorCode code;

    public FsException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public FsException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
    }

    /** Код помилки протоколу. */
    public ErrorCode code() {
        return code;
    }

    /** Перетворює помилку введення-виведення на помилку з кодом і поясненням українською. */
    public static FsException from(IOException e, Path path) {
        String p = "«" + path + "»";
        if (e instanceof NoSuchFileException) {
            return new FsException(ErrorCode.NOT_FOUND, p + " не знайдено", e);
        }
        if (e instanceof AccessDeniedException) {
            return new FsException(ErrorCode.ACCESS_DENIED, "Немає доступу до " + p, e);
        }
        if (e instanceof NotDirectoryException) {
            return new FsException(ErrorCode.INVALID_ARGUMENT, p + " не є каталогом", e);
        }
        if (e instanceof FileAlreadyExistsException) {
            return new FsException(ErrorCode.ALREADY_EXISTS, p + " уже існує", e);
        }
        if (e instanceof DirectoryNotEmptyException) {
            return new FsException(ErrorCode.IO_ERROR, "Каталог " + p + " не порожній", e);
        }
        String reason = e instanceof FileSystemException fse && fse.getReason() != null
                ? fse.getReason() : e.getMessage();
        if (reason != null && NO_SPACE.matcher(reason).find()) {
            return new FsException(ErrorCode.IO_ERROR, "Бракує місця на диску для " + p, e);
        }
        if (reason != null && IN_USE.matcher(reason).find()) {
            return new FsException(ErrorCode.IO_ERROR, p + " використовується іншою програмою", e);
        }
        return new FsException(ErrorCode.IO_ERROR, "Помилка доступу до " + p
                + (reason == null || reason.isBlank() ? "" : ": " + reason.strip()), e);
    }
}
