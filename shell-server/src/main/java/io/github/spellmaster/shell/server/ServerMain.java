package io.github.spellmaster.shell.server;

import io.github.spellmaster.shell.common.AppInfo;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.cli.AccountCommands;
import io.github.spellmaster.shell.server.command.CommandProcessor;
import io.github.spellmaster.shell.server.command.SessionOperations;
import io.github.spellmaster.shell.server.cli.CommandLine;
import io.github.spellmaster.shell.server.cli.ConsoleText;
import io.github.spellmaster.shell.server.cli.PasswordReader;
import io.github.spellmaster.shell.server.config.ServerConfig;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcBookmarkDao;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcOperationLogDao;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcUserDao;
import io.github.spellmaster.shell.server.db.DataAccessException;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.fs.FileSystemService;
import io.github.spellmaster.shell.server.net.ShellServer;
import io.github.spellmaster.shell.server.security.PasswordHasher;

import java.io.Console;
import java.io.IOException;
import java.io.PrintStream;
import java.net.BindException;
import java.nio.file.Path;

/**
 * Точка входу серверного застосунку: читає ключі запуску й налаштування, відкриває
 * (за потреби створює) базу даних і виконує дію з обліковими записами або запускає сервер.
 */
public final class ServerMain {

    /** Файл журналу подій сервера (поруч із базою даних). */
    static final String LOG_FILE = "shell-server.log";

    private ServerMain() {
    }

    public static void main(String[] args) {
        System.exit(run(args, ConsoleText.forConsole(System.out)));
    }

    static int run(String[] args, PrintStream out) {
        CommandLine cl;
        try {
            cl = CommandLine.parse(args);
        } catch (IllegalArgumentException e) {
            out.println("Помилка: " + e.getMessage());
            out.print(CommandLine.USAGE);
            return 2;
        }
        if (cl.action() == CommandLine.Action.HELP) {
            out.print(CommandLine.USAGE);
            return 0;
        }
        try {
            ServerConfig config = ServerConfig.load(cl.config());
            Database db = Database.open(config.database());
            UserAccounts accounts = new UserAccounts(new JdbcUserDao(db), new PasswordHasher());
            if (cl.action() != CommandLine.Action.RUN) {
                return new AccountCommands(accounts, PasswordReader.system(out), out).run(cl.action(), cl.login());
            }
            if (accounts.count() == 0) {
                offerFirstUser(accounts, out);
            }
            Path logFile = config.database().resolveSibling(LOG_FILE);
            ServerLogging.configure(logFile, out);
            JdbcOperationLogDao operationLog = new JdbcOperationLogDao(db);
            SessionOperations operations = new SessionOperations(operationLog);
            CommandProcessor commands = new CommandProcessor(new FileSystemService(), new JdbcBookmarkDao(db),
                    operationLog, operations);
            ShellServer server = new ShellServer(config.port(), accounts, commands);
            server.start();
            out.println(AppInfo.NAME + " server: порт " + server.port() + ", база даних " + db.file()
                    + ", користувачів: " + accounts.count() + ". Зупинити — Ctrl+C.");
            if (accounts.count() == 0) {
                out.println("Користувачів ще немає. Створіть першого: запустіть сервер із ключем --add-user <логін>");
            }
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                server.close();
                operations.close();  // незавершені операції скасовуються й записують журнал
                ServerLogging.append(logFile, "Роботу сервера завершено");
            }, "shell-shutdown"));
            server.awaitStop();
            return 0;
        } catch (BindException e) {
            out.println("Помилка: порт уже зайнятий іншою програмою — змініть port у файлі server.properties");
            return 1;
        } catch (IOException | IllegalArgumentException | DataAccessException e) {
            out.println("Помилка: " + e.getMessage());
            return 1;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        }
    }

    /**
     * Встановлений сервер запускають ярликом, без ключів, тож першого користувача пропонується створити
     * одразу: без нього клієнт не зможе увійти. Без консолі (вивід перенаправлено) нічого не запитується.
     */
    private static void offerFirstUser(UserAccounts accounts, PrintStream out) {
        Console console = System.console();
        if (console == null) {
            return;
        }
        out.println("Користувачів ще немає. Створіть першого - під цим логіном клієнт входитиме на сервер.");
        AccountCommands commands = new AccountCommands(accounts, PasswordReader.system(out), out);
        for (int attempt = 0; attempt < 3 && accounts.count() == 0; attempt++) {
            String login = console.readLine("%s", ConsoleText.fit("Логін (Enter — пропустити): ", console.charset()));
            if (login == null || login.isBlank()) {
                return;
            }
            commands.run(CommandLine.Action.ADD_USER, login.strip());
        }
    }
}
