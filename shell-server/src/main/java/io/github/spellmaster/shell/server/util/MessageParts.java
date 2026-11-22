package io.github.spellmaster.shell.server.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToLongFunction;

/**
 * Поділ довгого переліку (вміст каталогу, необроблені об'єкти) на частини, кожна з яких вміщується
 * в одне повідомлення протоколу.
 */
public final class MessageParts {

    /**
     * Символів тексту в одній частині. У JSON символ може зайняти до шести (наприклад, U+2028),
     * тож навіть тоді частина менша за межу протоколу в 16 млн.
     */
    public static final long CHARS = 2_000_000;

    private MessageParts() {
    }

    /**
     * @param chars розмір одного елемента в символах
     * @return щонайменше одна частина (для порожнього переліку — порожня), порядок збережено
     */
    public static <T> List<List<T>> split(List<T> items, ToLongFunction<T> chars) {
        List<List<T>> parts = new ArrayList<>();
        int from = 0;
        long used = 0;
        for (int i = 0; i < items.size(); i++) {
            long next = chars.applyAsLong(items.get(i));
            if (i > from && used + next > CHARS) {
                parts.add(items.subList(from, i));
                from = i;
                used = 0;
            }
            used += next;
        }
        parts.add(items.subList(from, items.size()));
        return parts;
    }
}
