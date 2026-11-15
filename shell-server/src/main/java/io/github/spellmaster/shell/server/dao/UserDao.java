package io.github.spellmaster.shell.server.dao;

import io.github.spellmaster.shell.server.security.PasswordHash;

import java.util.List;
import java.util.Optional;

/** Доступ до облікових записів користувачів (таблиця {@code users}). */
public interface UserDao {

    /**
     * Створює обліковий запис.
     *
     * @throws io.github.spellmaster.shell.server.db.DuplicateKeyException якщо логін уже зайнятий
     */
    User create(String login, PasswordHash password);

    /** Пошук за логіном без урахування регістру. */
    Optional<User> findByLogin(String login);

    Optional<User> findById(long id);

    /** Усі користувачі, впорядковані за логіном. */
    List<User> findAll();

    /** @return {@code false}, якщо користувача немає */
    boolean updatePassword(long id, PasswordHash password);

    /** Видаляє користувача разом із його закладками й записами журналу. */
    boolean delete(long id);

    int count();
}
