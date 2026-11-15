package io.github.spellmaster.shell.server.account;

/** Дію з обліковим записом виконати не можна; повідомлення — для адміністратора чи користувача. */
public class AccountException extends RuntimeException {

    public AccountException(String message) {
        super(message);
    }
}
