package io.github.spellmaster.shell.server.operation.state;

import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.FailureResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Життєвий цикл файлової операції — контекст шаблону State.
 *
 * <p>Сам не перевіряє, у якому стані операція: кожну подію передає поточному стану, а той вирішує,
 * що робити і в який стан перейти. Події надходять із двох потоків: потік операції починає й завершує
 * її, потік з'єднання скасовує та передає рішення щодо конфліктів. Переходи синхронізовано, а надсилання
 * повідомлень і очікування користувача блокування не утримують, тому скасувати операцію можна будь-коли.
 */
public final class OperationLifecycle {

    private final Consumer<ServerMessage> client;
    private volatile LifecycleState state = new CreatedState();

    /** @param client надсилання повідомлень клієнту */
    public OperationLifecycle(Consumer<ServerMessage> client) {
        this.client = Objects.requireNonNull(client, "client");
    }

    /** Поточний стан. */
    public OperationState state() {
        return state.kind();
    }

    /** Чи можна обробляти наступний об'єкт. */
    public boolean canContinue() {
        return state.canContinue();
    }

    /** Операцію почато; скасована до початку лишається скасованою. */
    public synchronized void start() {
        state.start(this);
    }

    /** Усі кроки виконано; скасована операція лишається скасованою. */
    public synchronized void complete(boolean withFailures) {
        state.complete(this, withFailures);
    }

    /** Операцію не можна виконати. */
    public synchronized void fail() {
        state.fail(this);
    }

    /** @return {@code false}, якщо операцію вже закінчено й скасовувати нічого */
    public synchronized boolean cancel() {
        return state.cancel(this);
    }

    /** Повідомляє клієнта про хід виконання, якщо операція ще виконується. */
    public void report(ProgressResponse progress) {
        state.report(progress, client);
    }

    /**
     * Запитує, що робити з конфліктом імен, і чекає на відповідь.
     *
     * @return дія або {@code null}, якщо операцію скасовано
     */
    public ConflictAction resolveConflict(ConflictResponse question) {
        return state.resolveConflict(question, client);
    }

    /** @return {@code false}, якщо операція не чекає на рішення */
    public boolean decide(ConflictAction action, boolean applyToAll) {
        return state.decide(action, applyToAll);
    }

    /** Повідомляє про помилку об'єкта й чекає, доки користувач вирішить: продовжити чи скасувати. */
    public void confirmContinue(FailureResponse notice) {
        state.confirmContinue(notice, client);
    }

    /** @return {@code false}, якщо операція не чекає через помилку */
    public boolean proceed(boolean applyToAll) {
        return state.proceed(applyToAll);
    }

    /** Перехід; викликається лише станами. */
    synchronized void transitionTo(LifecycleState next) {
        LifecycleState previous = state;
        state = next;
        previous.onExit();
    }
}
