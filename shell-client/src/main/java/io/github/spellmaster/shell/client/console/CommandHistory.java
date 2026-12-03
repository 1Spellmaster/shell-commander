package io.github.spellmaster.shell.client.console;

import java.util.ArrayList;
import java.util.List;

/**
 * Історія команд командного рядка: ↑ — попередня, ↓ — наступна. Рядок, який користувач почав вводити
 * до першого ↑, не губиться: після найновішої команди ↓ повертає саме його.
 */
public final class CommandHistory {

    /** Скільки команд пам'ятати. */
    public static final int LIMIT = 200;

    private final List<String> commands = new ArrayList<>();
    private int position;
    private String draft = "";

    /** Додає виконану команду. Порожня команда та повтор останньої не додаються. Навігація починається знову. */
    public void add(String command) {
        if (!command.isBlank() && (commands.isEmpty() || !commands.getLast().equals(command))) {
            commands.add(command);
            if (commands.size() > LIMIT) {
                commands.removeFirst();
            }
        }
        position = commands.size();
        draft = "";
    }

    /**
     * Попередня команда (↑).
     *
     * @param current текст, що зараз у рядку: запам'ятовується, якщо навігація лише починається
     * @return текст для рядка; якщо старіших команд немає — найстаріша (або {@code current}, якщо історія порожня)
     */
    public String previous(String current) {
        if (commands.isEmpty()) {
            return current;
        }
        if (position == commands.size()) {
            draft = current;
        }
        position = Math.max(0, position - 1);
        return commands.get(position);
    }

    /**
     * Наступна команда (↓); після найновішої — рядок, який вводили до навігації.
     *
     * @param current текст, що зараз у рядку: лишається, якщо навігації не було
     */
    public String next(String current) {
        if (position >= commands.size()) {
            return current;
        }
        if (position == commands.size() - 1) {
            position = commands.size();
            return draft;
        }
        position++;
        return commands.get(position);
    }

    /** Команди від найстарішої до найновішої. */
    public List<String> commands() {
        return List.copyOf(commands);
    }
}
