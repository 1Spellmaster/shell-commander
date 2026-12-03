package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.connection.ResponseHandler;
import io.github.spellmaster.shell.client.console.ConsoleFormat;
import io.github.spellmaster.shell.client.operation.CommandText;
import io.github.spellmaster.shell.common.model.Bookmark;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Закладки користувача (ФВ-15) — спільні для меню «Закладки» і вікна керування. Кожна дія — команда
 * {@code bookmark} мовою оболонки; сервер у відповідь надсилає актуальний перелік, і він замінює {@link #list()}.
 */
final class Bookmarks {

    private final MainWindow window;
    private final Connection connection;
    private final CommandConsole console;
    private final ObservableList<Bookmark> list = FXCollections.observableArrayList();

    Bookmarks(MainWindow window, Connection connection, CommandConsole console) {
        this.window = window;
        this.connection = connection;
        this.console = console;
    }

    /** Перелік закладок, як його востаннє надіслав сервер. */
    ObservableList<Bookmark> list() {
        return list;
    }

    /** Отримує перелік без виводу в командний рядок (наприклад, коли відкривається меню). */
    void refresh(Consumer<String> onError) {
        send(CommandText.bookmarkList(), false, onError);
    }

    /** Додає закладку на каталог. */
    void add(String name, String directory, Consumer<String> onError) {
        command(() -> CommandText.bookmarkAdd(name, directory), onError);
    }

    void delete(Bookmark bookmark, Consumer<String> onError) {
        command(() -> CommandText.bookmarkDelete(bookmark.name()), onError);
    }

    /** Відкриває каталог закладки в активній панелі ({@code bookmark go}). */
    void go(Bookmark bookmark, Consumer<String> onError) {
        FilePanel panel = window.active();
        String command;
        try {
            command = CommandText.bookmarkGo(bookmark.name());
        } catch (IllegalArgumentException e) {
            onError.accept(e.getMessage());
            return;
        }
        console.echo(panel.directory(), command);
        List<FileInfo> parts = new ArrayList<>();
        try {
            connection.send(command, panel.directory(), new ResponseHandler() {
                @Override
                public void onMessage(ServerMessage message) {
                    if (message instanceof DirectoryResponse d) {
                        parts.addAll(d.entries());
                        if (!d.more()) {
                            panel.show(d.path(), d.parent(), parts);
                            panel.focus();
                        }
                    } else if (message instanceof ErrorResponse e) {
                        console.error(e.message());
                        onError.accept(e.message());
                    }
                }

                @Override
                public void onConnectionLost(String reason) {
                    onError.accept(reason);
                }
            });
        } catch (ConnectionException e) {
            console.error(e.getMessage());
            onError.accept(e.getMessage());
        }
    }

    @FunctionalInterface
    private interface CommandSupplier {
        String get();
    }

    private void command(CommandSupplier command, Consumer<String> onError) {
        String text;
        try {
            text = command.get();
        } catch (IllegalArgumentException e) {
            onError.accept(e.getMessage());
            return;
        }
        send(text, true, onError);
    }

    private void send(String command, boolean echo, Consumer<String> onError) {
        String directory = window.active().directory();
        if (echo) {
            console.echo(directory, command);
        }
        try {
            connection.send(command, directory, message -> {
                if (message instanceof BookmarksResponse r) {
                    list.setAll(r.bookmarks());
                    if (echo) {
                        console.print(ConsoleFormat.bookmarks(r.bookmarks()));
                    }
                } else if (message instanceof ErrorResponse e) {
                    if (echo) {
                        console.error(e.message());
                    }
                    onError.accept(e.message());
                }
            });
        } catch (ConnectionException e) {
            onError.accept(e.getMessage());
        }
    }

    /** Назва нової закладки за замовчуванням — ім'я каталогу; для кореня диска — літера: «C». */
    static String defaultName(String directory) {
        if (directory == null) {
            return "";
        }
        String d = directory.endsWith("\\") ? directory.substring(0, directory.length() - 1) : directory;
        String name = d.substring(d.lastIndexOf('\\') + 1);
        return name.endsWith(":") ? name.substring(0, name.length() - 1) : name;
    }
}
