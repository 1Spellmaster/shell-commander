package io.github.spellmaster.shell.server.interpreter;

import io.github.spellmaster.shell.common.model.NameMask;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;

import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Термінальні вирази мови оболонки: значення, що не складаються з інших виразів. */
public final class Terms {

    private Terms() {
    }

    /** Шлях до файлу чи каталогу: повний або відносно поточного каталогу. */
    public record PathTerm(String text) implements Expression<Path> {
        @Override
        public Path interpret(Context context) throws CommandException {
            return context.resolve(text);
        }
    }

    /** Маска імені з {@code *} і {@code ?}; кілька масок розділяються крапкою з комою. */
    public record MaskTerm(String text) implements Expression<NameMask> {
        @Override
        public NameMask interpret(Context context) throws CommandException {
            try {
                return NameMask.of(text);
            } catch (IllegalArgumentException e) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT, e.getMessage());
            }
        }
    }

    /** Ім'я файлу чи каталогу без шляху (для перейменування) або назва закладки. */
    public record NameTerm(String text) implements Expression<String> {
        private static final String FORBIDDEN = "\\/:*?\"<>|";

        @Override
        public String interpret(Context context) throws CommandException {
            String name = text.strip();
            if (name.isEmpty() || name.equals(".") || name.equals("..")) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT, "Некоректне ім’я «" + text + "»");
            }
            for (char c : name.toCharArray()) {
                if (FORBIDDEN.indexOf(c) >= 0 || c < ' ') {
                    throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                            "Ім’я «" + name + "» містить недопустимий символ «" + c + "»");
                }
            }
            return name;
        }
    }

    /** Розмір у байтах із необов'язковим множником: {@code 500}, {@code 10k}, {@code 1.5m}, {@code 2g}. */
    public record SizeTerm(String text) implements Expression<Long> {
        private static final Pattern SIZE = Pattern.compile("(\\d+(?:[.,]\\d+)?)([kmg]?)b?");

        @Override
        public Long interpret(Context context) throws CommandException {
            return parse(text);
        }

        static long parse(String text) throws CommandException {
            Matcher m = SIZE.matcher(text.strip().toLowerCase(Locale.ROOT));
            if (!m.matches()) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                        "Некоректний розмір «" + text + "» (приклади: 500, 10k, 1.5m, 2g)");
            }
            double value = Double.parseDouble(m.group(1).replace(',', '.'));
            long factor = switch (m.group(2)) {
                case "k" -> 1L << 10;
                case "m" -> 1L << 20;
                case "g" -> 1L << 30;
                default -> 1;
            };
            return Math.round(value * factor);
        }
    }

    /** Дата у форматі {@code дд.мм.рррр} або {@code рррр-мм-дд}. */
    public record DateTerm(String text) implements Expression<LocalDate> {
        private static final DateTimeFormatter DOTTED = DateTimeFormatter.ofPattern("d.M.uuuu")
                .withResolverStyle(ResolverStyle.STRICT);
        /** Наступна за датою доба ще має рік із чотирьох цифр: час у базі даних порівнюється як рядок. */
        private static final int MAX_YEAR = 9998;

        @Override
        public LocalDate interpret(Context context) throws CommandException {
            String t = text.strip();
            LocalDate date;
            try {
                date = t.contains("-") ? LocalDate.parse(t) : LocalDate.parse(t, DOTTED);
            } catch (DateTimeParseException e) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                        "Некоректна дата «" + text + "» (формат дд.мм.рррр)");
            }
            if (date.getYear() < 1 || date.getYear() > MAX_YEAR) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                        "Рік у даті «" + text + "» має бути від 1 до " + MAX_YEAR);
            }
            return date;
        }
    }

    /** Перелік типів операцій через кому: {@code copy,del}. */
    public record TypesTerm(String text) implements Expression<Set<OperationType>> {
        @Override
        public Set<OperationType> interpret(Context context) throws CommandException {
            Set<OperationType> types = EnumSet.noneOf(OperationType.class);
            for (String part : text.split(",")) {
                String t = part.strip().toLowerCase(Locale.ROOT);
                if (t.isEmpty()) {
                    continue;
                }
                types.add(switch (t) {
                    case "copy" -> OperationType.COPY;
                    case "move" -> OperationType.MOVE;
                    case "ren", "rename" -> OperationType.RENAME;
                    case "del", "delete" -> OperationType.DELETE;
                    case "mkdir", "md" -> OperationType.MKDIR;
                    case "find" -> OperationType.FIND;
                    default -> throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                            "Невідомий тип операції «" + part.strip() + "» (copy, move, ren, del, mkdir, find)");
                });
            }
            if (types.isEmpty()) {
                throw new CommandException(ErrorCode.INVALID_ARGUMENT,
                        "Не вказано жодного типу операції (copy, move, ren, del, mkdir, find)");
            }
            return types;
        }
    }

    /** Ціле додатне число. */
    public record NumberTerm(String text) implements Expression<Integer> {
        @Override
        public Integer interpret(Context context) throws CommandException {
            try {
                int value = Integer.parseInt(text.strip());
                if (value > 0) {
                    return value;
                }
            } catch (NumberFormatException ignored) {
                // повідомлення нижче
            }
            throw new CommandException(ErrorCode.INVALID_ARGUMENT, "Очікується додатне число, а не «" + text + "»");
        }
    }
}
