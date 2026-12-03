package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.connection.ResponseHandler;
import io.github.spellmaster.shell.client.console.CommandKind;
import io.github.spellmaster.shell.client.console.ConsoleFormat;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.BookmarksResponse;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import io.github.spellmaster.shell.common.protocol.message.TextResponse;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Виконує команди, введені в командному рядку (ФВ-13). Команду інтерпретує сервер — так само, як і ті,
 * що формують дії інтерфейсу, — а клієнт розподіляє результат ({@link CommandKind}): перехід показує
 * активна панель, файлова операція йде через вікно ходу виконання, решта виводиться текстом.
 */
final class CommandRunner {

    private final MainWindow window;
    private final Connection connection;
    private final CommandConsole console;
    private final OperationsController operations;
    private final ZoneId zone = ZoneId.systemDefault();

    CommandRunner(MainWindow window, Connection connection, CommandConsole console, OperationsController operations) {
        this.window = window;
        this.connection = connection;
        this.console = console;
        this.operations = operations;
    }

    /** Виконує команду від імені активної панелі: її каталог — поточний для відносних шляхів. */
    void execute(String command) {
        FilePanel panel = window.active();
        String directory = panel.directory();
        console.echo(directory, command);
        CommandKind kind = CommandKind.of(command);
        if (kind.operation() == OperationType.DELETE && !OperationDialogs.confirm(window.stage(), "Видалення",
                "Виконати видалення?", command + "\n\nВидалені об’єкти не потрапляють до кошика.", "Видалити")) {
            console.print("Видалення скасовано");  // НФВ-04: небезпечна дія — лише після підтвердження
            return;
        }
        switch (kind.category()) {
            case OPERATION, FIND -> operations.typed(command, kind.operation(), panel);
            case NAVIGATE -> send(command, directory, new Output(panel, true));
            case OUTPUT -> send(command, directory, new Output(panel, false));
        }
    }

    private void send(String command, String directory, Output handler) {
        try {
            connection.send(command, directory, handler);
        } catch (ConnectionException e) {
            console.error(e.getMessage());
        }
    }

    /** Відповідь на команду без ходу виконання. */
    private final class Output implements ResponseHandler {
        private final FilePanel panel;
        private final boolean navigate;
        private final List<FileInfo> parts = new ArrayList<>();

        Output(FilePanel panel, boolean navigate) {
            this.panel = panel;
            this.navigate = navigate;
        }

        @Override
        public void onMessage(ServerMessage message) {
            switch (message) {
                case DirectoryResponse d -> {
                    parts.addAll(d.entries());
                    if (!d.more()) {
                        directory(d.path(), d.parent());
                    }
                }
                case DrivesResponse d -> console.print(ConsoleFormat.drives(d.drives()));
                case BookmarksResponse b -> console.print(ConsoleFormat.bookmarks(b.bookmarks()));
                case LogResponse l -> console.print(ConsoleFormat.log(l.entries(), zone));
                case TextResponse t -> console.print(t.text());
                case ErrorResponse e -> console.error(e.message());
                default -> {
                    // інших відповідей на такі команди сервер не надсилає
                }
            }
        }

        private void directory(String path, String parent) {
            if (navigate) {
                panel.show(path, parent, parts);  // cd, bookmark go: перехід видно в панелі й у запрошенні
            } else {
                console.print(ConsoleFormat.listing(path, parts, zone));
            }
        }

        @Override
        public void onConnectionLost(String reason) {
            console.error(reason);
        }
    }
}
