package io.github.spellmaster.shell.common.protocol.message;

/**
 * Хід виконання тривалої операції; сервер надсилає такі повідомлення періодично.
 * Значення {@code -1} у полях «усього» означає, що загальний обсяг ще підраховується.
 *
 * @param requestId      номер запиту, яким запущено операцію
 * @param currentPath    об'єкт, що обробляється зараз; може бути {@code null}
 * @param processedItems оброблено об'єктів
 * @param totalItems     усього об'єктів або -1
 * @param processedBytes оброблено байтів
 * @param totalBytes     усього байтів або -1
 */
public record ProgressResponse(long requestId, String currentPath, long processedItems, long totalItems,
                               long processedBytes, long totalBytes) implements ServerMessage {

    /** Відсоток виконання 0…100 (за байтами, якщо їх відомо, інакше за кількістю об'єктів) або -1. */
    public int percent() {
        if (totalBytes > 0) {
            return (int) Math.min(100, processedBytes * 100 / totalBytes);
        }
        if (totalItems > 0) {
            return (int) Math.min(100, processedItems * 100 / totalItems);
        }
        return totalItems == 0 ? 100 : -1;
    }
}
