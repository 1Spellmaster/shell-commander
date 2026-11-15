package io.github.spellmaster.shell.common.protocol.message;

/**
 * Скасування тривалої операції (ФВ-16): копіювання, переміщення, видалення або пошуку.
 * Уже оброблені об'єкти залишаються в стані на момент скасування.
 *
 * @param id       номер цього запиту
 * @param targetId номер запиту, яким операцію було запущено
 */
public record CancelRequest(long id, long targetId) implements ClientMessage {
}
