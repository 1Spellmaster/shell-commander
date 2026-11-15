package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.common.model.SearchCriteria;

import java.nio.file.Path;
import java.util.List;

/**
 * Файлові операції, які запускають команди оболонки. Операції виконуються у фоні;
 * про хід і результат вони повідомляють клієнта самі.
 */
public interface FileOperations {

    void copy(List<Path> sources, Path target) throws CommandException;

    void move(List<Path> sources, Path target) throws CommandException;

    void rename(Path source, String newName) throws CommandException;

    void delete(List<Path> paths) throws CommandException;

    void mkdir(Path path) throws CommandException;

    void find(SearchCriteria criteria) throws CommandException;
}
