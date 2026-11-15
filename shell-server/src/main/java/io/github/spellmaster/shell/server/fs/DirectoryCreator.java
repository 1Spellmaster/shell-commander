package io.github.spellmaster.shell.server.fs;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** Творець каталогів: читає час зміни й ознаку «прихований»; розмір каталогу не обчислюється. */
public final class DirectoryCreator extends FsObjectCreator {

    @Override
    protected FsObject createObject(Path path, BasicFileAttributes known) throws IOException {
        BasicFileAttributes attrs = known != null ? known : attributes(path);
        return new DirectoryObject(path, name(path), attrs.lastModifiedTime().toInstant(), hidden(path, attrs));
    }
}
