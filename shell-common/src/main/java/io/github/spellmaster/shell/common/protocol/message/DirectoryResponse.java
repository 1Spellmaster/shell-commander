package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.FileInfo;

import java.util.List;
import java.util.Objects;

/**
 * Вміст каталогу (ФВ-02, ФВ-03) — відповідь на команди переходу й перегляду каталогу.
 *
 * @param requestId номер запиту
 * @param path      повний шлях каталогу
 * @param parent    шлях батьківського каталогу; {@code null} для кореня диска
 * @param entries   файли й підкаталоги
 */
public record DirectoryResponse(long requestId, String path, String parent, List<FileInfo> entries)
        implements ServerMessage {

    public DirectoryResponse {
        Objects.requireNonNull(path, "path");
        entries = entries == null ? List.of() : List.copyOf(entries);
    }
}
