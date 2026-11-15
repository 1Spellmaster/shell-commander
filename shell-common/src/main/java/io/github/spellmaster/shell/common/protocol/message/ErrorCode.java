package io.github.spellmaster.shell.common.protocol.message;

/** Код помилки у відповіді сервера; клієнт обирає реакцію за кодом, а показує текст повідомлення. */
public enum ErrorCode {
    BAD_MESSAGE("Некоректне повідомлення протоколу"),
    NOT_AUTHENTICATED("Потрібно увійти в систему"),
    AUTH_FAILED("Неправильний логін або пароль"),
    SYNTAX_ERROR("Помилка в команді"),
    INVALID_ARGUMENT("Неприпустиме значення параметра"),
    NOT_FOUND("Файл або каталог не знайдено"),
    ALREADY_EXISTS("Об’єкт із таким іменем уже існує"),
    ACCESS_DENIED("Немає доступу"),
    IO_ERROR("Помилка введення-виведення"),
    INTERNAL_ERROR("Внутрішня помилка сервера");

    private final String title;

    ErrorCode(String title) {
        this.title = title;
    }

    /** Типовий опис помилки українською. */
    public String title() {
        return title;
    }
}
