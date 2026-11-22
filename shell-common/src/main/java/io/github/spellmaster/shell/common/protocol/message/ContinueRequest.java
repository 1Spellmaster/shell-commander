package io.github.spellmaster.shell.common.protocol.message;

/**
 * Відповідь користувача «Продовжити» на помилку об'єкта ({@link FailureResponse}): об'єкт лишається
 * необробленим, операція переходить до наступного. Відповіддю «Скасувати» є {@link CancelRequest}.
 *
 * @param id         номер цього запиту
 * @param targetId   номер запиту, яким було запущено операцію
 * @param applyToAll більше не зупинятися на помилках цієї операції; їх перелік буде в результаті
 */
public record ContinueRequest(long id, long targetId, boolean applyToAll) implements ClientMessage {
}
