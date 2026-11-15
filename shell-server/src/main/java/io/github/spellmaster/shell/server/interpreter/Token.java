package io.github.spellmaster.shell.server.interpreter;

/**
 * Лексема команди.
 *
 * @param text     текст (для рядка в лапках — без лапок)
 * @param quoted   {@code true} для рядка в лапках: такий текст ніколи не вважається ключовим словом
 * @param position номер першого символу в рядку команди (від 1)
 */
public record Token(String text, boolean quoted, int position) {

    /** Чи є лексема заданим ключовим словом (без урахування регістру; рядки в лапках — ні). */
    public boolean is(String keyword) {
        return !quoted && text.equalsIgnoreCase(keyword);
    }

    /** Чи є лексема параметром виду {@code -size}. */
    public boolean isOption() {
        return !quoted && text.length() > 1 && text.charAt(0) == '-' && Character.isLetter(text.charAt(1));
    }

    @Override
    public String toString() {
        return quoted ? "\"" + text + "\"" : text;
    }
}
