package io.github.spellmaster.shell.common.protocol;

import java.io.IOException;

/**
 * Повідомлення довше за {@link Protocol#MAX_MESSAGE_LENGTH}: отримувач не зміг би його прочитати,
 * тому його не надіслано. У потік нічого не записано, з'єднання придатне далі.
 */
public class MessageTooLongException extends IOException {

    public MessageTooLongException(String message) {
        super(message);
    }
}
