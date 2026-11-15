package io.github.spellmaster.shell.server.cli;

import io.github.spellmaster.shell.server.account.AccountException;
import io.github.spellmaster.shell.server.account.UserAccounts;
import io.github.spellmaster.shell.server.dao.User;

import java.io.PrintStream;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;

/** Виконання дій з обліковими записами, заданих ключами запуску сервера. */
public final class AccountCommands {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
            .withZone(ZoneId.systemDefault());

    private final UserAccounts accounts;
    private final PasswordReader passwords;
    private final PrintStream out;

    public AccountCommands(UserAccounts accounts, PasswordReader passwords, PrintStream out) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.out = out;
    }

    /**
     * Виконує дію.
     *
     * @return код завершення процесу: 0 — успішно, 1 — помилка
     */
    public int run(CommandLine.Action action, String login) {
        try {
            switch (action) {
                case ADD_USER -> {
                    char[] password = newPassword();
                    if (password == null) {
                        return 1;
                    }
                    User user = accounts.addUser(login, password);
                    Arrays.fill(password, '\0');
                    out.println("Створено користувача «" + user.login() + "».");
                }
                case CHANGE_PASSWORD -> {
                    char[] password = newPassword();
                    if (password == null) {
                        return 1;
                    }
                    accounts.changePassword(login, password);
                    Arrays.fill(password, '\0');
                    out.println("Пароль користувача «" + login + "» змінено.");
                }
                case DELETE_USER -> {
                    accounts.deleteUser(login);
                    out.println("Користувача «" + login + "» видалено разом із закладками та журналом операцій.");
                }
                case LIST_USERS -> listUsers();
                default -> throw new IllegalArgumentException("Не дія з обліковими записами: " + action);
            }
            return 0;
        } catch (AccountException e) {
            out.println("Помилка: " + e.getMessage());
            return 1;
        }
    }

    private char[] newPassword() {
        char[] first = passwords.read("Пароль: ");
        char[] second = first == null ? null : passwords.read("Повторіть пароль: ");
        if (first == null || second == null) {
            out.println("Помилка: пароль не введено.");
            return null;
        }
        boolean same = Arrays.equals(first, second);
        Arrays.fill(second, '\0');
        if (!same) {
            Arrays.fill(first, '\0');
            out.println("Помилка: паролі не збігаються.");
            return null;
        }
        return first;
    }

    private void listUsers() {
        List<User> users = accounts.listUsers();
        if (users.isEmpty()) {
            out.println("Користувачів немає. Створіть першого: java -jar shell-server.jar --add-user <логін>");
            return;
        }
        out.println("Користувачі (" + users.size() + "):");
        for (User u : users) {
            out.printf("  %-32s створено %s%n", u.login(), DATE.format(u.createdAt()));
        }
    }
}
