package io.github.spellmaster.shell.client.ui;

import javafx.scene.control.DatePicker;
import javafx.scene.layout.Region;
import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

/** Поля дати у форматі дд.мм.рррр для вікон пошуку й журналу. */
final class DateFields {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private DateFields() {
    }

    static DatePicker create() {
        DatePicker p = new DatePicker();
        p.setPromptText("дд.мм.рррр");
        p.setPrefWidth(140);
        p.setMaxWidth(Region.USE_PREF_SIZE);
        p.setConverter(new StringConverter<>() {
            @Override
            public String toString(LocalDate date) {
                return date == null ? "" : DATE.format(date);
            }

            @Override
            public LocalDate fromString(String text) {
                return text == null || text.isBlank() ? null : LocalDate.parse(text.strip(), DATE);
            }
        });
        return p;
    }

    /**
     * Дата з поля: введений, але ще не підтверджений Enter текст теж враховується.
     *
     * @param which «Початкова» чи «Кінцева» — для пояснення помилки
     * @return дата або {@code null}, якщо поле порожнє
     * @throws IllegalArgumentException якщо текст не є датою
     */
    static LocalDate value(DatePicker picker, String which) {
        String text = picker.getEditor().getText();
        try {
            LocalDate value = picker.getConverter().fromString(text);
            picker.setValue(value);
            return value;
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(which + " дата «" + text.strip() + "» некоректна (формат дд.мм.рррр)");
        }
    }
}
