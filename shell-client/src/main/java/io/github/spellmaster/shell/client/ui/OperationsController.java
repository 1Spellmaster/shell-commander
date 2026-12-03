package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.console.ConsoleFormat;
import io.github.spellmaster.shell.client.operation.CommandText;
import io.github.spellmaster.shell.client.operation.OperationTracker;
import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import javafx.scene.control.Dialog;
import javafx.stage.Window;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Файлові операції головного вікна (ФВ-07…10, 16): F5 — копіювати, F6 — перемістити чи перейменувати,
 * Shift+F6 — перейменувати на місці, F7 — створити каталог, F8 і Delete — видалити.
 *
 * <p>Джерело — виділені об'єкти активної панелі (або об'єкт під курсором), призначення — каталог протилежної.
 * Дія формує команду мовою оболонки, тож сервер виконує її так само, як введену вручну. Поки операція
 * триває, з панелями можна працювати; після неї обидві панелі оновлюються. Команду й результат видно
 * у виводі командного рядка.
 */
final class OperationsController {

    private final MainWindow window;
    private final Connection connection;
    private final CommandConsole console;

    /** @param console вивід командного рядка: туди потрапляють команди, які формують дії, і їхні результати */
    OperationsController(MainWindow window, Connection connection, CommandConsole console) {
        this.window = window;
        this.connection = connection;
        this.console = console;
    }

    /**
     * Файлова операція чи пошук, введені в командному рядку (команду там уже показано). Хід виконання
     * й запитання — ті самі вікна, що й для F5–F8, а результат і помилки виводяться в командний рядок.
     */
    void typed(String command, OperationType type, FilePanel source) {
        launch(type, command, () -> command, source, (result, stayed) -> {
            if (type != OperationType.FIND) {
                refresh(source, null);
            }
        }, true);
    }

    /** F5. */
    void copy() {
        FilePanel source = window.active();
        List<FileInfo> chosen = chosen(source);
        if (chosen.isEmpty()) {
            return;
        }
        String what = what(chosen);
        askTarget("Копіювання", "Копіювати " + what + " до каталогу:", "Копіювати").ifPresent(target ->
                launch(OperationType.COPY, "Копіювання: " + what + " до «" + target + "»",
                        () -> CommandText.copy(paths(chosen), target), source,
                        (result, stayed) -> {
                            if (result.clean() && stayed) {
                                source.clearMarks();  // усе скопійовано — виділення більше не потрібне
                            }
                            refresh(source, null);
                        }));
    }

    /** F6: якщо для одного об'єкта введено лише ім'я (без «\», «/» і «:») — це перейменування (ФВ-08). */
    void move() {
        FilePanel source = window.active();
        List<FileInfo> chosen = chosen(source);
        if (chosen.isEmpty()) {
            return;
        }
        String what = what(chosen);
        Optional<String> target = askTarget("Переміщення",
                "Перемістити " + what + " до каталогу" + (chosen.size() == 1 ? " або перейменувати:" : ":"),
                "Перемістити");
        if (target.isEmpty()) {
            return;
        }
        String to = target.get();
        if (chosen.size() == 1 && isPlainName(to)) {
            rename(source, chosen.getFirst(), to);
            return;
        }
        Set<String> leaving = names(chosen);
        launch(OperationType.MOVE, "Переміщення: " + what + " до «" + to + "»",
                () -> CommandText.move(paths(chosen), to), source,
                (result, stayed) -> refresh(source, stayed ? source.nameAfter(leaving) : null));
    }

    /** Shift+F6: перейменувати об'єкт під курсором. */
    void renameInPlace() {
        FilePanel source = window.active();
        FileInfo current = source.cursor();
        if (current == null) {
            window.showMessage("Поставте курсор на файл або каталог, який треба перейменувати");
            return;
        }
        OperationDialogs.askText(owner(), "Перейменування", "Нове ім’я для «" + current.name() + "»:",
                current.name(), "Перейменувати", !current.directory())
                .ifPresent(name -> rename(source, current, name));
    }

    private void rename(FilePanel source, FileInfo object, String newName) {
        if (newName.equals(object.name())) {
            return;  // нічого не змінилося
        }
        launch(OperationType.RENAME, "Перейменування: «" + object.name() + "» на «" + newName + "»",
                () -> CommandText.rename(object.path(), newName), source,
                (result, stayed) -> refresh(source, stayed && result.state() == OperationState.COMPLETED ? newName : null));
    }

    /** F7: ім'я або шлях нового каталогу; відносний шлях — від каталогу активної панелі. */
    void mkdir() {
        FilePanel panel = window.active();
        if (panel.directory() == null) {
            return;
        }
        OperationDialogs.askText(owner(), "Створення каталогу", "Створити каталог у «" + panel.directory() + "»:",
                "", "Створити", false).ifPresent(name ->
                launch(OperationType.MKDIR, "Створення каталогу: «" + name + "»", () -> CommandText.mkdir(name),
                        panel, (result, stayed) -> refresh(panel, stayed && isPlainName(name) ? name : null)));
    }

    /** F8, Delete: після підтвердження (ФВ-09). */
    void delete() {
        FilePanel source = window.active();
        List<FileInfo> chosen = chosen(source);
        if (chosen.isEmpty() || !OperationDialogs.confirmDelete(owner(), chosen)) {
            return;
        }
        Set<String> leaving = names(chosen);
        launch(OperationType.DELETE, "Видалення: " + what(chosen), () -> CommandText.delete(paths(chosen)), source,
                (result, stayed) -> refresh(source, stayed ? source.nameAfter(leaving) : null));
    }

    // ------------------------------------------------------------------ виконання

    @FunctionalInterface
    private interface CommandSupplier {
        String get();
    }

    /**
     * Надсилає команду й показує хід операції.
     *
     * @param source панель, з каталогу якої беруться відносні шляхи
     * @param after  що зробити з панелями після завершення (окрім розриву з'єднання); другий аргумент —
     *               чи панель {@code source} досі показує той самий каталог
     */
    private void launch(OperationType type, String description, CommandSupplier command, FilePanel source,
                        BiConsumer<OperationTracker.Result, Boolean> after) {
        launch(type, description, command, source, after, false);
    }

    /** @param typed команду введено в командному рядку: результат лише виводиться туди, без діалогів */
    private void launch(OperationType type, String description, CommandSupplier command, FilePanel source,
                        BiConsumer<OperationTracker.Result, Boolean> after, boolean typed) {
        String directory = source.directory();
        String text;
        try {
            text = command.get();
        } catch (IllegalArgumentException e) {
            OperationDialogs.error(owner(), type.title(), e.getMessage());
            return;
        }
        if (!typed) {
            console.echo(directory, text);  // дія інтерфейсу — це команда тієї самої мови
        }
        Run run = new Run(type, description, typed,
                result -> after.accept(result, String.valueOf(directory).equalsIgnoreCase(String.valueOf(source.directory()))));
        try {
            run.tracker = OperationTracker.start(connection, text, directory, run);
        } catch (ConnectionException e) {
            run.progress.close();
            console.error(e.getMessage());
            if (!typed) {
                OperationDialogs.error(owner(), type.title(), e.getMessage());
            }
        }
    }

    /** Одна запущена операція: її вікно ходу виконання й відкрите запитання. */
    private final class Run implements OperationTracker.View {
        private final OperationType type;
        private final boolean typed;
        private final Consumer<OperationTracker.Result> after;
        private final ProgressWindow progress;
        private OperationTracker tracker;
        private Dialog<?> question;

        Run(OperationType type, String description, boolean typed, Consumer<OperationTracker.Result> after) {
            this.type = type;
            this.typed = typed;
            this.after = after;
            this.progress = new ProgressWindow(owner(), type.title(), description, this::cancel);
        }

        private void cancel() {
            if (tracker != null && tracker.cancel()) {
                progress.cancelling();
            }
        }

        @Override
        public void progress(ProgressResponse p) {
            progress.update(p);
        }

        @Override
        public void found(List<FileInfo> part) {
            if (!part.isEmpty()) {
                console.print(ConsoleFormat.found(part));
            }
        }

        @Override
        public void conflict(ConflictResponse conflict, OperationTracker.Question q) {
            if (q.isOpen()) {
                question = OperationDialogs.conflict(progress.window(), type, conflict, q);
            }
        }

        @Override
        public void failure(Failure failure, OperationTracker.Question q) {
            if (q.isOpen()) {
                question = OperationDialogs.failure(progress.window(), failure, q);
            }
        }

        @Override
        public void finished(OperationTracker.Result result) {
            closeWindows();
            after.accept(result);
            report(type, result, typed);
        }

        @Override
        public void connectionLost(String reason) {
            closeWindows();  // про розрив повідомляє головне вікно
            console.error(reason);
        }

        private void closeWindows() {
            if (question != null) {
                question.close();  // відповідь уже не потрібна: запитання закрито трекером
                question = null;
            }
            progress.close();
        }
    }

    private void report(OperationType type, OperationTracker.Result result, boolean typed) {
        String message = result.message() != null ? result.message() : type.title() + ": " + result.state().title();
        boolean failed = result.rejected() || result.state() == OperationState.FAILED;
        if (failed && result.failures().isEmpty()) {
            console.error(message);
        } else {
            console.print(message);
        }
        if (!result.failures().isEmpty()) {
            console.print(ConsoleFormat.failures(result.failures()));
        }
        window.showMessage(message);
        window.operationFinished();
        if (typed) {
            return;  // у командному рядку результат уже виведено
        }
        if (result.rejected() && result.failures().isEmpty()) {
            OperationDialogs.error(owner(), type.title(), message);
        } else if (!result.failures().isEmpty()) {
            OperationDialogs.failures(owner(), type.title(), message, result.failures());
        } else if (result.state() == OperationState.FAILED) {
            OperationDialogs.error(owner(), type.title(), message);
        }
    }

    // ------------------------------------------------------------------ допоміжне

    private List<FileInfo> chosen(FilePanel panel) {
        if (panel.directory() == null) {
            return List.of();
        }
        List<FileInfo> chosen = panel.chosen();
        if (chosen.isEmpty()) {
            window.showMessage("Не вибрано жодного файлу чи каталогу");
        }
        return chosen;
    }

    private Optional<String> askTarget(String title, String header, String action) {
        String initial = window.passive().directory();
        return OperationDialogs.askText(owner(), title, header, initial == null ? "" : initial, action, false);
    }

    /** Оновлює обидві панелі; у панелі-джерелі курсор стає на {@code select}, якщо його задано. */
    private void refresh(FilePanel source, String select) {
        source.refresh(select);
        (source == window.left() ? window.right() : window.left()).refresh();
    }

    private Window owner() {
        return window.stage();
    }

    /** «файл «звіт.txt»», «каталог «Фото»» або «3 об'єкти». */
    static String what(List<FileInfo> chosen) {
        if (chosen.size() == 1) {
            FileInfo f = chosen.getFirst();
            return (f.directory() ? "каталог «" : "файл «") + f.name() + "»";
        }
        return Formats.objects(chosen.size());
    }

    /** Просте ім'я без шляху: для F6 — ознака перейменування, для F7 — ім'я, на яке поставити курсор. */
    static boolean isPlainName(String text) {
        return !text.equals(".") && !text.equals("..")
                && text.indexOf('\\') < 0 && text.indexOf('/') < 0 && text.indexOf(':') < 0;
    }

    private static List<String> paths(List<FileInfo> chosen) {
        return chosen.stream().map(FileInfo::path).toList();
    }

    private static Set<String> names(List<FileInfo> chosen) {
        return chosen.stream().map(FileInfo::name).collect(Collectors.toSet());
    }
}
