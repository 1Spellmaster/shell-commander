package io.github.spellmaster.shell.client.operation;

import io.github.spellmaster.shell.common.model.SearchCriteria;

import java.util.List;

/**
 * Команди мови оболонки, які формують дії інтерфейсу (F5–F8): кнопка й клавіша дають ту саму команду,
 * що й ручне введення, тож сервер виконує їх однаково.
 *
 * <p>Кожен шлях та ім'я беруться в лапки цілком: аргументи розділяють лише пробіл і табуляція, а пробіли
 * на початку чи в кінці імені — частина імені, тому їх не обрізають.
 */
public final class CommandText {

    private CommandText() {
    }

    /** {@code copy "джерело"... "каталог"}. */
    public static String copy(List<String> sources, String target) {
        return transfer("copy", sources, target);
    }

    /** {@code move "джерело"... "каталог"}. */
    public static String move(List<String> sources, String target) {
        return transfer("move", sources, target);
    }

    /** {@code ren "об'єкт" "нове ім'я"}. */
    public static String rename(String path, String newName) {
        if (newName.indexOf('\\') >= 0 || newName.indexOf('/') >= 0) {
            throw new IllegalArgumentException("Нове ім’я не може містити «\\» чи «/»");
        }
        return "ren " + quote(path) + " " + quote(newName);
    }

    /** {@code del "об'єкт"...}. */
    public static String delete(List<String> paths) {
        if (paths.isEmpty()) {
            throw new IllegalArgumentException("Не вибрано, що видалити");
        }
        StringBuilder sb = new StringBuilder("del");
        paths.forEach(p -> sb.append(' ').append(quote(p)));
        return sb.toString();
    }

    /** {@code mkdir "каталог"}; відносний шлях — від поточного каталогу запиту. */
    public static String mkdir(String path) {
        return "mkdir " + quote(path);
    }

    /**
     * {@code find "маска" in "каталог" [-size від..до] [-date від..до] [-norec]}: розміри — точно в байтах,
     * дати — у форматі {@code рррр-мм-дд}; відсутня межа діапазону лишається порожньою.
     */
    public static String find(SearchCriteria criteria) {
        StringBuilder sb = new StringBuilder("find ").append(quote(criteria.getMask()))
                .append(" in ").append(quote(criteria.getStartDirectory()));
        if (criteria.getMinSize() != null || criteria.getMaxSize() != null) {
            sb.append(" -size ").append(bound(criteria.getMinSize())).append("..").append(bound(criteria.getMaxSize()));
        }
        if (criteria.getModifiedFrom() != null || criteria.getModifiedTo() != null) {
            sb.append(" -date ").append(bound(criteria.getModifiedFrom())).append("..")
                    .append(bound(criteria.getModifiedTo()));
        }
        if (!criteria.isRecursive()) {
            sb.append(" -norec");
        }
        return sb.toString();
    }

    private static String bound(Object value) {
        return value == null ? "" : value.toString();  // Long — цифри, LocalDate — ISO рррр-мм-дд
    }

    private static String transfer(String command, List<String> sources, String target) {
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("Не вибрано жодного об’єкта");
        }
        StringBuilder sb = new StringBuilder(command);
        sources.forEach(s -> sb.append(' ').append(quote(s)));
        return sb.append(' ').append(quote(target)).toString();
    }

    /**
     * Аргумент у лапках. Порожній аргумент — помилка, а не поточний каталог: інакше помилкове введення
     * могло б застосувати операцію не до того об'єкта. Лапок в іменах Windows не буває.
     *
     * @throws IllegalArgumentException якщо аргумент порожній або містить лапки
     */
    public static String quote(String argument) {
        if (argument.isEmpty()) {
            throw new IllegalArgumentException("Шлях або ім’я не може бути порожнім");
        }
        if (argument.indexOf('"') >= 0) {
            throw new IllegalArgumentException("Шлях або ім’я не може містити лапки «\"»");
        }
        return "\"" + argument + "\"";
    }
}
