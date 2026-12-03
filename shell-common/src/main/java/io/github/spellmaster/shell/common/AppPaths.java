package io.github.spellmaster.shell.common;

import java.nio.file.Path;

/**
 * Де лежать файли налаштувань і дані програми.
 *
 * <p>Запущена з папки пакета чи з IDE програма працює з файлами в робочому каталозі. Встановленій програмі
 * (інсталятор задає властивість {@value #USER_DATA_PROPERTY}) писати у власну папку в «Program Files»
 * не можна, тож її налаштування, база даних і журнал лежать у {@code %APPDATA%\<назва>}.
 */
public final class AppPaths {

    /** Системна властивість із назвою папки даних у {@code %APPDATA%}, наприклад {@code Shell}. */
    public static final String USER_DATA_PROPERTY = "shell.userData";

    private AppPaths() {
    }

    /** Файл налаштувань за замовчуванням: у папці даних користувача або в робочому каталозі. */
    public static Path defaultFile(String name) {
        String folder = System.getProperty(USER_DATA_PROPERTY);
        if (folder == null || folder.isBlank()) {
            return Path.of(name);
        }
        return userDataDir(folder.strip(), System.getenv("APPDATA"), System.getProperty("user.home")).resolve(name);
    }

    /**
     * Папка даних користувача.
     *
     * @param appData значення {@code APPDATA}; якщо його немає — {@code <домашній каталог>\AppData\Roaming}
     */
    static Path userDataDir(String folder, String appData, String home) {
        Path base = appData != null && !appData.isBlank() ? Path.of(appData) : Path.of(home, "AppData", "Roaming");
        return base.resolve(folder);
    }
}
