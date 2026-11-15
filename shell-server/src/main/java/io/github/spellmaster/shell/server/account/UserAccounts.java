package io.github.spellmaster.shell.server.account;

import io.github.spellmaster.shell.server.dao.User;
import io.github.spellmaster.shell.server.dao.UserDao;
import io.github.spellmaster.shell.server.db.DuplicateKeyException;
import io.github.spellmaster.shell.server.security.PasswordHash;
import io.github.spellmaster.shell.server.security.PasswordHasher;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Облікові записи користувачів сервера: створення, зміна пароля, видалення, перевірка входу.
 *
 * <p>Облікові записи створює адміністратор сервера (ключі запуску {@code --add-user} тощо),
 * тому доступ до файлової системи отримують лише відомі серверу користувачі (НФВ-03).
 * Інший спосіб реєстрації (наприклад, із клієнта) може використовувати цей самий клас.
 */
public final class UserAccounts {

    /** Найменша довжина пароля. */
    public static final int MIN_PASSWORD_LENGTH = 6;
    private static final int MAX_PASSWORD_LENGTH = 128;
    private static final Pattern LOGIN = Pattern.compile("[\\p{L}\\p{N}._-]{3,32}");

    private final UserDao users;
    private final PasswordHasher hasher;
    /** Хеш, з яким порівнюється пароль невідомого користувача, щоб час відповіді не видавав, чи існує логін. */
    private final PasswordHash dummy;

    public UserAccounts(UserDao users, PasswordHasher hasher) {
        this.users = users;
        this.hasher = hasher;
        this.dummy = hasher.hash("dummy-password".toCharArray());
    }

    /**
     * Створює обліковий запис.
     *
     * @throws AccountException якщо логін або пароль не відповідають правилам чи логін уже зайнятий
     */
    public User addUser(String login, char[] password) {
        String name = checkLogin(login);
        checkPassword(password);
        try {
            return users.create(name, hasher.hash(password));
        } catch (DuplicateKeyException e) {
            throw new AccountException("Користувач «" + name + "» уже існує");
        }
    }

    /** Змінює пароль користувача. */
    public void changePassword(String login, char[] newPassword) {
        checkPassword(newPassword);
        User user = require(login);
        users.updatePassword(user.id(), hasher.hash(newPassword));
    }

    /** Видаляє користувача разом із його закладками й журналом операцій. */
    public void deleteUser(String login) {
        users.delete(require(login).id());
    }

    /** Усі користувачі за алфавітом. */
    public List<User> listUsers() {
        return users.findAll();
    }

    public int count() {
        return users.count();
    }

    /**
     * Перевіряє логін і пароль (ФВ-01).
     * Якщо хеш пароля обчислено застарілими параметрами, після успішного входу його буде оновлено.
     *
     * @return користувач або порожнє значення, якщо логін невідомий чи пароль неправильний
     */
    public Optional<User> authenticate(String login, char[] password) {
        Optional<User> found = login == null ? Optional.empty() : users.findByLogin(login.strip());
        if (found.isEmpty()) {
            hasher.verify(password, dummy);  // однаковий час відповіді для відомих і невідомих логінів
            return Optional.empty();
        }
        User user = found.get();
        if (!hasher.verify(password, user.password())) {
            return Optional.empty();
        }
        if (hasher.needsRehash(user.password())) {
            PasswordHash fresh = hasher.hash(password);
            users.updatePassword(user.id(), fresh);
            user = new User(user.id(), user.login(), fresh, user.createdAt());
        }
        return Optional.of(user);
    }

    private User require(String login) {
        return users.findByLogin(login == null ? "" : login.strip())
                .orElseThrow(() -> new AccountException("Користувача «" + login + "» не знайдено"));
    }

    private static String checkLogin(String login) {
        String name = login == null ? "" : login.strip();
        if (!LOGIN.matcher(name).matches()) {
            throw new AccountException("Логін має містити від 3 до 32 символів: літери, цифри, «.», «_» або «-»");
        }
        return name;
    }

    private static void checkPassword(char[] password) {
        if (password == null || password.length < MIN_PASSWORD_LENGTH) {
            throw new AccountException("Пароль має містити щонайменше " + MIN_PASSWORD_LENGTH + " символів");
        }
        if (password.length > MAX_PASSWORD_LENGTH) {
            throw new AccountException("Пароль довший за " + MAX_PASSWORD_LENGTH + " символів");
        }
    }
}
