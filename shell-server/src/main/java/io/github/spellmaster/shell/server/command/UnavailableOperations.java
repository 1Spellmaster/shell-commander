package io.github.spellmaster.shell.server.command;

import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.server.interpreter.CommandException;
import io.github.spellmaster.shell.server.interpreter.FileOperations;

import java.nio.file.Path;
import java.util.List;

/** Файлові операції, коли їх виконання до сервера ще не підключено: команда розбирається, але не виконується. */
public final class UnavailableOperations implements FileOperations {

    private static CommandException unavailable(String command) {
        return new CommandException(ErrorCode.INVALID_ARGUMENT,
                "Команду «" + command + "» розпізнано, але виконання файлових операцій на сервері не підключено");
    }

    @Override
    public void copy(List<Path> sources, Path target) throws CommandException {
        throw unavailable("copy");
    }

    @Override
    public void move(List<Path> sources, Path target) throws CommandException {
        throw unavailable("move");
    }

    @Override
    public void rename(Path source, String newName) throws CommandException {
        throw unavailable("ren");
    }

    @Override
    public void delete(List<Path> paths) throws CommandException {
        throw unavailable("del");
    }

    @Override
    public void mkdir(Path path) throws CommandException {
        throw unavailable("mkdir");
    }

    @Override
    public void find(SearchCriteria criteria) throws CommandException {
        throw unavailable("find");
    }
}
