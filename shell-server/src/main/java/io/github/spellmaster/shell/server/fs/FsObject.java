package io.github.spellmaster.shell.server.fs;

import java.nio.file.Path;

/**
 * Об'єкт файлової системи сервера: файл, каталог або диск.
 * Це «продукт» шаблону Factory Method — об'єкти створюють нащадки {@link FsObjectCreator},
 * а код сервера працює з ними через цей інтерфейс.
 */
public sealed interface FsObject permits FileObject, DirectoryObject, DriveObject {

    /** Ім'я: для файлу й каталогу — остання частина шляху, для диска — корінь, наприклад {@code C:\}. */
    String name();

    /** Повний шлях. */
    Path path();

    /** {@code true} для каталогів і дисків — об'єктів, у які можна перейти. */
    boolean isContainer();
}
