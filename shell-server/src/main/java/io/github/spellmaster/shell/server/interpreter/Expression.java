package io.github.spellmaster.shell.server.interpreter;

/**
 * Вираз мови оболонки — абстрактний вираз шаблону Interpreter.
 *
 * <p>Кожне правило граматики подано окремим класом-записом. Термінальні вирази (шлях, маска,
 * розмір, дата, ім'я) обчислюють значення, нетермінальні (команди) складаються з інших виразів
 * і виконують дію. Обчислення відбувається в контексті {@link Context}, який дає доступ
 * до файлової системи, поточного каталогу, закладок, журналу й відповідей клієнту.
 *
 * @param <T> результат обчислення
 */
@FunctionalInterface
public interface Expression<T> {

    T interpret(Context context) throws CommandException;
}
