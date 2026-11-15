package io.github.spellmaster.shell.server.fs;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** Творець файлів: читає розмір, час зміни й ознаку «прихований». */
public final class FileCreator extends FsObjectCreator {

    @Override
    protected FsObject createObject(Path path, BasicFileAttributes known) throws IOException {
        BasicFileAttributes attrs = known != null ? known : attributes(path);
        return new FileObject(path, name(path), attrs.size(), attrs.lastModifiedTime().toInstant(),
                hidden(path, attrs));
    }
}
