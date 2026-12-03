package io.github.spellmaster.shell.server.cli;

import io.github.spellmaster.shell.common.AppPaths;
import io.github.spellmaster.shell.server.config.ServerConfig;

import java.nio.file.Path;

/**
 * Ключі запуску сервера.
 *
 * @param config файл налаштувань
 * @param action дія
 * @param login  логін для дій з обліковими записами; інакше {@code null}
 */
public record CommandLine(Path config, Action action, String login) {

    /** Що зробити під час запуску. */
    public enum Action {
        RUN, ADD_USER, CHANGE_PASSWORD, DELETE_USER, LIST_USERS, HELP
    }

    /** Довідка з ключів запуску. */
    public static final String USAGE = """
            Використання: java -jar shell-server.jar [--config <файл>] [дія]

            Без дії сервер запускається й очікує підключень клієнтів.
            Дії з обліковими записами:
              --add-user <логін>      створити користувача (пароль запитується двічі)
              --passwd <логін>        змінити пароль користувача
              --delete-user <логін>   видалити користувача з його закладками й журналом
              --list-users            показати всіх користувачів
              --help                  ця довідка

            --config <файл>           файл налаштувань (за замовчуванням server.properties;
                                      у встановленій програмі - %APPDATA%\\Shell\\server.properties)
            """;

    /**
     * Розбирає аргументи командного рядка.
     *
     * @throws IllegalArgumentException якщо ключ невідомий, бракує значення або задано кілька дій
     */
    public static CommandLine parse(String... args) {
        Path config = AppPaths.defaultFile(ServerConfig.DEFAULT_FILE);
        Action action = Action.RUN;
        String login = null;
        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            Action next = switch (arg) {
                case "--add-user" -> Action.ADD_USER;
                case "--passwd" -> Action.CHANGE_PASSWORD;
                case "--delete-user" -> Action.DELETE_USER;
                case "--list-users" -> Action.LIST_USERS;
                case "--help", "-h", "/?" -> Action.HELP;
                case "--config" -> null;
                default -> throw new IllegalArgumentException("Невідомий ключ «" + arg + "»");
            };
            if (next == null) {
                config = Path.of(value(args, ++i, arg));
                continue;
            }
            if (action != Action.RUN) {
                throw new IllegalArgumentException("Можна вказати лише одну дію");
            }
            action = next;
            if (next == Action.ADD_USER || next == Action.CHANGE_PASSWORD || next == Action.DELETE_USER) {
                login = value(args, ++i, arg);
            }
        }
        return new CommandLine(config, action, login);
    }

    private static String value(String[] args, int index, String key) {
        if (index >= args.length || args[index].startsWith("--")) {
            throw new IllegalArgumentException("Після ключа " + key + " потрібне значення");
        }
        return args[index];
    }
}
