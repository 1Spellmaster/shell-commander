package io.github.spellmaster.shell.common.protocol.message;

/**
 * Повідомлення протоколу обміну між клієнтом і сервером.
 * Кожне повідомлення передається одним рядком JSON; тип повідомлення визначає поле {@code type}
 * (див. {@link io.github.spellmaster.shell.common.protocol.MessageType}).
 */
public sealed interface Message permits ClientMessage, ServerMessage {
}
