package io.github.spellmaster.shell.client.operation;

import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.model.SearchCriteria;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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

    /** Слова типів операцій для {@code log -type}. */
    private static final Map<OperationType, String> TYPE_WORDS = new EnumMap<>(Map.of(
            OperationType.COPY, "copy", OperationType.MOVE, "move", OperationType.RENAME, "ren",
            OperationType.DELETE, "del", OperationType.MKDIR, "mkdir", OperationType.FIND, "find"));

    /**
     * {@code log [-from рррр-мм-дд] [-to рррр-мм-дд] [-type copy,del] -limit n}. Якщо обрано всі типи,
     * {@code -type} не додається.
     *
     * @param types типи операцій; порожній набір — помилка (нічого показувати)
     */
    public static String log(LocalDate from, LocalDate to, Set<OperationType> types, int limit) {
        if (types.isEmpty()) {
            throw new IllegalArgumentException("Оберіть хоча б один тип операції");
        }
        if (limit <= 0) {
            throw new IllegalArgumentException("Кількість записів має бути додатною");
        }
        StringBuilder sb = new StringBuilder("log");
        if (from != null) {
            sb.append(" -from ").append(from);
        }
        if (to != null) {
            sb.append(" -to ").append(to);
        }
        if (!types.containsAll(TYPE_WORDS.keySet())) {
            sb.append(" -type ").append(TYPE_WORDS.entrySet().stream().filter(e -> types.contains(e.getKey()))
                    .map(Map.Entry::getValue).collect(Collectors.joining(",")));
        }
        return sb.append(" -limit ").append(limit).toString();
    }

    /** {@code bookmark list}. */
    public static String bookmarkList() {
        return "bookmark list";
    }

    /** {@code bookmark add "назва" "каталог"}. */
    public static String bookmarkAdd(String name, String directory) {
        return "bookmark add " + quote(name) + " " + quote(directory);
    }

    /** {@code bookmark go "назва"}. */
    public static String bookmarkGo(String name) {
        return "bookmark go " + quote(name);
    }

    /** {@code bookmark del "назва"}. */
    public static String bookmarkDelete(String name) {
        return "bookmark del " + quote(name);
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
