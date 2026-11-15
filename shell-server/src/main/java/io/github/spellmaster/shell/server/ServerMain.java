package io.github.spellmaster.shell.server;

import io.github.spellmaster.shell.common.AppInfo;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.cli.AccountCommands;
import io.github.spellmaster.shell.server.cli.CommandLine;
import io.github.spellmaster.shell.server.cli.PasswordReader;
import io.github.spellmaster.shell.server.config.ServerConfig;
import io.github.spellmaster.shell.server.dao.jdbc.JdbcUserDao;
import io.github.spellmaster.shell.server.db.DataAccessException;
import io.github.spellmaster.shell.server.db.Database;
import io.github.spellmaster.shell.server.security.PasswordHasher;

import java.io.IOException;
import java.io.PrintStream;

/**
 * Точка входу серверного застосунку: читає ключі запуску й налаштування, відкриває
 * (за потреби створює) базу даних і виконує обрану дію.
 */
public final class ServerMain {

    private ServerMain() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out));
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
            out.println(AppInfo.NAME + " server: база даних " + db.file() + ", користувачів: " + accounts.count());
            if (accounts.count() == 0) {
                out.println("Користувачів ще немає. Створіть першого: java -jar shell-server.jar --add-user <логін>");
            }
            return 0;
        } catch (IOException | IllegalArgumentException | DataAccessException e) {
            out.println("Помилка: " + e.getMessage());
            return 1;
        }
    }
}
