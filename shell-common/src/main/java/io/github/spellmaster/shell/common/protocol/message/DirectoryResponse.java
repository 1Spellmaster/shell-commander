package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.FileInfo;

import java.util.List;
import java.util.Objects;

/**
 * Вміст каталогу (ФВ-02, ФВ-03) — відповідь на команди переходу й перегляду каталогу.
 * Великий каталог надходить кількома повідомленнями з тим самим номером запиту: в усіх, крім
 * останнього, {@code more} дорівнює {@code true}, а клієнт складає їхні переліки в тому самому порядку.
 *
 * @param requestId номер запиту
 * @param path      повний шлях каталогу
 * @param parent    шлях батьківського каталогу; {@code null} для кореня диска
 * @param entries   файли й підкаталоги (або їхня частина)
 * @param more      чи буде наступна частина
 */
public record DirectoryResponse(long requestId, String path, String parent, List<FileInfo> entries, boolean more)
        implements ServerMessage {

    public DirectoryResponse {
        Objects.requireNonNull(path, "path");
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    /** Вміст каталогу, що вміщується в одне повідомлення. */
    public DirectoryResponse(long requestId, String path, String parent, List<FileInfo> entries) {
        this(requestId, path, parent, entries, false);
    }
}
