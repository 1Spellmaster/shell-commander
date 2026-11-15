package io.github.spellmaster.shell.common.protocol.message;

import io.github.spellmaster.shell.common.model.DriveInfo;

import java.util.List;

/**
 * Перелік дисків сервера (ФВ-04).
 *
 * @param requestId номер запиту
 * @param drives    диски в порядку літер
 */
public record DrivesResponse(long requestId, List<DriveInfo> drives) implements ServerMessage {

    public DrivesResponse {
        drives = drives == null ? List.of() : List.copyOf(drives);
    }
}
