package io.github.spellmaster.shell.client.ui;

/**
 * Дані з вікна входу (ФВ-01), уже перевірені.
 *
 * @param host     адреса сервера
 * @param port     порт сервера
 * @param login    логін
 * @param password пароль; очищається після надсилання
 */
public record LoginInput(String host, int port, String login, char[] password) {

    /**
     * Перевіряє введене користувачем.
     *
     * @throws IllegalArgumentException з поясненням, що виправити
     */
    public static LoginInput parse(String host, String port, String login, char[] password) {
        String h = host == null ? "" : host.strip();
        if (h.isEmpty()) {
            throw new IllegalArgumentException("Вкажіть адресу сервера");
        }
        int p;
        try {
            p = Integer.parseInt(port == null ? "" : port.strip());
        } catch (NumberFormatException e) {
            p = -1;
        }
        if (p < 1 || p > 65_535) {
            throw new IllegalArgumentException("Порт має бути числом від 1 до 65535");
        }
        String l = login == null ? "" : login.strip();
        if (l.isEmpty()) {
            throw new IllegalArgumentException("Вкажіть логін");
        }
        if (password == null || password.length == 0) {
            throw new IllegalArgumentException("Вкажіть пароль");
        }
        return new LoginInput(h, p, l, password);
    }

    /** Адреса у вигляді {@code host:port}. */
    public String address() {
        return host + ":" + port;
    }
}
