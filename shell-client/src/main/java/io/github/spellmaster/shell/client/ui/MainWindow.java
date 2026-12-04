package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionStatus;
import io.github.spellmaster.shell.client.panel.PanelSettings;
import io.github.spellmaster.shell.client.panel.SortKey;
import io.github.spellmaster.shell.common.AppInfo;
import io.github.spellmaster.shell.common.model.DriveInfo;
import io.github.spellmaster.shell.common.model.DriveType;
import io.github.spellmaster.shell.common.model.NameMask;
import io.github.spellmaster.shell.client.operation.CommandText;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.Bookmark;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Separator;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextInputDialog;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToolBar;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Головне вікно клієнта: меню, панель інструментів, дві файлові панелі, вивід і рядок команд, нижня панель
 * функціональних клавіш і рядок стану. Tab перемикає активну панель (ФВ-05): її об'єкти — джерело операцій
 * (F5–F8, {@link OperationsController}), а каталог протилежної — місце призначення.
 */
public final class MainWindow {

    private static final double WIDTH = 1100;
    private static final double HEIGHT = 700;

    /** Дії, що стосуються з'єднання й застосунку. */
    public interface Actions {
        void connect();

        void disconnect();

        void exit();
    }

    private final Stage stage;
    private final FilePanel left;
    private final FilePanel right;
    private final SplitPane panels;
    private final Label status = new Label();
    private final Label message = new Label();
    private final OperationsController operations;
    private final CommandConsole console;
    private final CommandRunner runner;
    private final SplitPane workspace;
    private final SearchWindow search;
    private final Bookmarks bookmarks;
    private final Menu bookmarkMenu = new Menu("Закладки");
    private BookmarksWindow bookmarksWindow;
    private LogWindow log;
    private final Menu files = new Menu("Файли");
    private final HBox functionKeys;
    private final MenuItem connect = new MenuItem("Підключитися…");
    private final MenuItem disconnect = new MenuItem("Відключитися");
    private final CheckMenuItem hidden = new CheckMenuItem("Показувати приховані");
    private final ToggleButton hiddenButton = new ToggleButton("Приховані");
    private final ToolBar tools;
    private FilePanel active;
    private boolean started;

    public MainWindow(Stage stage, Connection connection, Actions actions) {
        this.stage = stage;
        left = new FilePanel("Ліва панель", connection, this::activate);
        right = new FilePanel("Права панель", connection, this::activate);
        for (FilePanel p : List.of(left, right)) {
            p.setOnGroupMarking(this::markGroup);
        }
        panels = new SplitPane(left, right);
        console = new CommandConsole(command -> execute(command));
        console.setOnEscape(() -> active.focus());
        operations = new OperationsController(this, connection, console);
        runner = new CommandRunner(this, connection, console, operations);
        bookmarks = new Bookmarks(this, connection, console);
        for (FilePanel p : List.of(left, right)) {
            p.table().addEventHandler(KeyEvent.KEY_PRESSED, e -> {
                if (e.getCode() == KeyCode.DELETE && !e.isControlDown() && !e.isAltDown() && !e.isShiftDown()) {
                    operations.delete();
                    e.consume();
                }
            });
            p.addEventFilter(KeyEvent.KEY_PRESSED, e -> commandKey(p, e));
            p.table().addEventHandler(KeyEvent.KEY_TYPED, this::typeToCommandLine);
            p.directoryProperty().addListener((obs, was, now) -> {
                if (p == active) {
                    console.setDirectory(now);
                }
            });
        }
        workspace = new SplitPane(panels, console.output());
        workspace.setOrientation(Orientation.VERTICAL);
        workspace.setDividerPositions(0.74);
        SplitPane.setResizableWithParent(console.output(), false);  // місце при збільшенні вікна — панелям
        functionKeys = functionKeys();

        tools = new ToolBar(
                button("Оновити", "Ctrl+R", () -> active.refresh()),
                hiddenButton,
                button("Той самий каталог навпроти", "Ctrl+O", this::sameInOther),
                button("Поміняти панелі", "Ctrl+U", this::swap),
                new Separator(),
                button("Закладки", "Ctrl+B", this::showBookmarks),
                button("Журнал операцій", "Ctrl+J", this::showLog));
        hiddenButton.setTooltip(new Tooltip("Показувати приховані файли й каталоги (Ctrl+H)"));
        hiddenButton.setOnAction(e -> setHidden(hiddenButton.isSelected()));

        BorderPane root = new BorderPane(workspace);
        root.setTop(new VBox(menu(actions), tools));
        root.setBottom(new VBox(console.commandLine(), functionKeys, statusBar()));
        Scene scene = new Scene(root, WIDTH, HEIGHT);
        scene.getStylesheets().add(Objects.requireNonNull(
                MainWindow.class.getResource("shell.css"), "shell.css").toExternalForm());
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.TAB && !e.isControlDown() && !e.isAltDown() && started) {
                activate(active == left ? right : left);
                active.focus();
                e.consume();
            }
        });
        stage.setScene(scene);
        search = new SearchWindow(this, connection, console);  // після сцени: вікна беруть її стилі
        bookmarksWindow = new BookmarksWindow(this, bookmarks);
        log = new LogWindow(this, connection, console);
        activate(left);
        showStatus(ConnectionStatus.DISCONNECTED, null, null);
    }

    public Stage stage() {
        return stage;
    }

    public FilePanel left() {
        return left;
    }

    public FilePanel right() {
        return right;
    }

    public FilePanel active() {
        return active;
    }

    /** Протилежна до активної панель: її каталог — місце призначення операцій. */
    public FilePanel passive() {
        return active == left ? right : left;
    }

    // ------------------------------------------------------------------ побудова

    private MenuBar menu(Actions actions) {
        connect.setOnAction(e -> actions.connect());
        disconnect.setOnAction(e -> actions.disconnect());
        MenuItem exit = item("Вийти", null, actions::exit);

        MenuItem group = item("Виділити групу…  (сірий +)", null, () -> markGroup(active, true));
        MenuItem ungroup = item("Зняти виділення групи…  (сірий −)", null, () -> markGroup(active, false));
        MenuItem all = item("Виділити все", new KeyCodeCombination(KeyCode.A, KeyCombination.SHORTCUT_DOWN),
                () -> active.markByMask(NameMask.of("*"), true));
        MenuItem none = item("Зняти виділення", null, () -> active.clearMarks());

        hidden.setAccelerator(new KeyCodeCombination(KeyCode.H, KeyCombination.SHORTCUT_DOWN));
        hidden.setOnAction(e -> setHidden(hidden.isSelected()));
        Menu sort = new Menu("Сортувати", null,
                item("За іменем", new KeyCodeCombination(KeyCode.F3, KeyCombination.SHORTCUT_DOWN),
                        () -> active.sortBy(SortKey.NAME)),
                item("За розширенням", new KeyCodeCombination(KeyCode.F4, KeyCombination.SHORTCUT_DOWN),
                        () -> active.sortBy(SortKey.EXTENSION)),
                item("За датою зміни", new KeyCodeCombination(KeyCode.F5, KeyCombination.SHORTCUT_DOWN),
                        () -> active.sortBy(SortKey.MODIFIED)),
                item("За розміром", new KeyCodeCombination(KeyCode.F6, KeyCombination.SHORTCUT_DOWN),
                        () -> active.sortBy(SortKey.SIZE)));
        files.getItems().setAll(
                item("Копіювати…", new KeyCodeCombination(KeyCode.F5), operations::copy),
                item("Перемістити або перейменувати…", new KeyCodeCombination(KeyCode.F6), operations::move),
                item("Перейменувати…", new KeyCodeCombination(KeyCode.F6, KeyCombination.SHIFT_DOWN),
                        operations::renameInPlace),
                item("Створити каталог…", new KeyCodeCombination(KeyCode.F7), operations::mkdir),
                item("Видалити…", new KeyCodeCombination(KeyCode.F8), operations::delete),
                new SeparatorMenuItem(),
                item("Пошук…", new KeyCodeCombination(KeyCode.F7, KeyCombination.ALT_DOWN), this::showSearch),
                item("Журнал операцій…", new KeyCodeCombination(KeyCode.J, KeyCombination.SHORTCUT_DOWN), this::showLog));
        bookmarkMenu.getItems().setAll(
                item("Додати поточний каталог…", new KeyCodeCombination(KeyCode.D, KeyCombination.SHORTCUT_DOWN),
                        () -> addBookmark(stage, message -> OperationDialogs.error(stage, "Закладки", message))),
                item("Керування закладками…", new KeyCodeCombination(KeyCode.B, KeyCombination.SHORTCUT_DOWN),
                        this::showBookmarks),
                new SeparatorMenuItem());
        bookmarkMenu.setOnShowing(e -> bookmarks.refresh(message -> { }));  // перелік міг змінитися з командного рядка
        bookmarks.list().addListener((ListChangeListener<Bookmark>) c -> bookmarkItems());
        bookmarkItems();
        Menu view = new Menu("Вигляд", null,
                item("Оновити", new KeyCodeCombination(KeyCode.R, KeyCombination.SHORTCUT_DOWN), () -> active.refresh()),
                hidden, sort, new SeparatorMenuItem(),
                item("Той самий каталог в іншій панелі",
                        new KeyCodeCombination(KeyCode.O, KeyCombination.SHORTCUT_DOWN), this::sameInOther),
                item("Поміняти панелі місцями",
                        new KeyCodeCombination(KeyCode.U, KeyCombination.SHORTCUT_DOWN), this::swap),
                new SeparatorMenuItem(),
                item("Історія команд…", new KeyCodeCombination(KeyCode.F8, KeyCombination.ALT_DOWN),
                        () -> console.chooseFromHistory(stage)),
                item("Очистити вивід команд", null, console::clear),
                new SeparatorMenuItem(),
                item("Диск лівої панелі", new KeyCodeCombination(KeyCode.F1, KeyCombination.ALT_DOWN), left::showDrives),
                item("Диск правої панелі", new KeyCodeCombination(KeyCode.F2, KeyCombination.ALT_DOWN), right::showDrives));
        return new MenuBar(
                new Menu("Файл", null, connect, disconnect, new SeparatorMenuItem(), exit),
                files,
                new Menu("Виділення", null, group, ungroup, new SeparatorMenuItem(), all, none),
                bookmarkMenu,
                view);
    }

    private static MenuItem item(String text, KeyCombination key, Runnable action) {
        MenuItem item = new MenuItem(text);
        item.setAccelerator(key);
        item.setOnAction(e -> action.run());
        return item;
    }

    private static Button button(String text, String key, Runnable action) {
        Button b = new Button(text);
        b.setTooltip(new Tooltip(text + " (" + key + ")"));
        b.setFocusTraversable(false);
        b.setOnAction(e -> action.run());
        return b;
    }

    /** Нижня панель кнопок, що дублюють функціональні клавіші. */
    private HBox functionKeys() {
        HBox bar = new HBox(4,
                functionKey("F5 Копіювати", operations::copy),
                functionKey("F6 Перемістити", operations::move),
                functionKey("F7 Каталог", operations::mkdir),
                functionKey("F8 Видалити", operations::delete),
                functionKey("Alt+F7 Пошук", this::showSearch));
        bar.getStyleClass().add("function-keys");
        bar.setPadding(new Insets(3));
        return bar;
    }

    private Button functionKey(String text, Runnable action) {
        Button b = new Button(text);
        b.setMaxWidth(Double.MAX_VALUE);
        b.setFocusTraversable(false);
        b.setOnAction(e -> {
            active.focus();
            action.run();
        });
        HBox.setHgrow(b, Priority.ALWAYS);
        return b;
    }

    private HBox statusBar() {
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        message.setTextOverrun(OverrunStyle.ELLIPSIS);
        HBox bar = new HBox(12, status, gap, message);
        bar.getStyleClass().add("status-bar");
        bar.setPadding(new Insets(3, 8, 3, 8));
        return bar;
    }

    // ------------------------------------------------------------------ дії

    private void activate(FilePanel panel) {
        if (active == panel) {
            return;
        }
        active = panel;
        console.setDirectory(panel.directory());
        left.setActive(panel == left);
        right.setActive(panel == right);
        boolean show = panel.settings().showHidden();
        hidden.setSelected(show);
        hiddenButton.setSelected(show);
    }

    private void setHidden(boolean show) {
        hidden.setSelected(show);
        hiddenButton.setSelected(show);
        active.setShowHidden(show);
        active.focus();
    }

    /** Протилежна панель отримує налаштування активної — той самий каталог і сортування. */
    private void sameInOther() {
        passive().apply(active.settings());
    }

    /** Панелі обмінюються налаштуваннями (незмінні значення, тож копіювати їх не треба). */
    private void swap() {
        PanelSettings fromLeft = left.settings();
        PanelSettings fromRight = right.settings();
        left.apply(fromRight);
        right.apply(fromLeft);
        activate(passive());
        active.focus();
    }

    /** Виділення групи за маскою (ФВ-06): сірий «+» або «−», або пункт меню. */
    private void markGroup(FilePanel panel, boolean select) {
        TextInputDialog dialog = new TextInputDialog("*.*");
        dialog.initOwner(stage);
        dialog.setTitle(select ? "Виділити групу" : "Зняти виділення групи");
        dialog.setHeaderText(select ? "Виділити файли й каталоги за маскою" : "Зняти виділення за маскою");
        dialog.setContentText("Маска (* — будь-які символи, ? — один, кілька — через «;»):");
        // українські кнопки замість стандартних «OK» і «Cancel» (НФВ-04); результат дає кнопка з OK_DONE
        dialog.getDialogPane().getButtonTypes().setAll(
                new ButtonType(select ? "Виділити" : "Зняти виділення", ButtonBar.ButtonData.OK_DONE),
                new ButtonType("Скасувати", ButtonBar.ButtonData.CANCEL_CLOSE));
        dialog.showAndWait().ifPresent(text -> {
            try {
                panel.markByMask(NameMask.of(text), select);
            } catch (IllegalArgumentException e) {
                Alert alert = OperationDialogs.message(Alert.AlertType.ERROR, e.getMessage());
                alert.initOwner(stage);
                alert.setHeaderText(null);
                alert.showAndWait();
            }
        });
        panel.focus();
    }

    /** Alt+F7 (ФВ-11). */
    private void showSearch() {
        search.show();
    }

    SearchWindow search() {
        return search;
    }

    // ------------------------------------------------------------------ закладки й журнал (ФВ-14, ФВ-15)

    private void showBookmarks() {
        bookmarksWindow.show();
    }

    private void showLog() {
        log.show();
    }

    /** Пункти меню «Закладки» після постійних: кожна закладка відкриває свій каталог в активній панелі. */
    private void bookmarkItems() {
        ObservableList<MenuItem> items = bookmarkMenu.getItems();
        items.remove(3, items.size());
        if (bookmarks.list().isEmpty()) {
            MenuItem none = new MenuItem("Закладок немає");
            none.setDisable(true);
            items.add(none);
            return;
        }
        for (Bookmark b : bookmarks.list()) {
            MenuItem go = new MenuItem(b.name() + "    " + b.path());
            go.setMnemonicParsing(false);  // «_» у назві — не мнемоніка
            go.setOnAction(e -> bookmarks.go(b, message -> OperationDialogs.error(stage, "Закладки", message)));
            items.add(go);
        }
    }

    /** Запитує назву й додає закладку на каталог активної панелі (Ctrl+D). */
    void addBookmark(Window owner, Consumer<String> onError) {
        String directory = active.directory();
        if (directory == null) {
            return;
        }
        OperationDialogs.askText(owner, "Нова закладка", "Назва закладки для каталогу «" + directory + "»:",
                Bookmarks.defaultName(directory), "Додати", false)
                .ifPresent(name -> bookmarks.add(name, directory, onError));
    }

    /** Операцію завершено: відкритий журнал показує й її. */
    void operationFinished() {
        log.operationFinished();
    }

    Bookmarks bookmarks() {
        return bookmarks;
    }

    BookmarksWindow bookmarksWindow() {
        return bookmarksWindow;
    }

    LogWindow log() {
        return log;
    }

    // ------------------------------------------------------------------ командний рядок (ФВ-13)

    private void execute(String command) {
        runner.execute(command);
    }

    /**
     * Enter у панелі, коли в командному рядку є текст, виконує команду; Ctrl+Enter дописує в рядок
     * ім'я об'єкта під курсором (у лапках), щоб не набирати його.
     */
    private void commandKey(FilePanel panel, KeyEvent e) {
        if (e.getCode() != KeyCode.ENTER || e.isAltDown() || e.isShiftDown()) {
            return;
        }
        if (e.isShortcutDown()) {
            FileInfo current = panel.cursor();
            if (current != null) {
                String text = console.input().getText();
                console.type((text.isEmpty() || text.endsWith(" ") ? "" : " ") + CommandText.quote(current.name()) + " ");
            }
            e.consume();
        } else if (!console.isEmpty()) {
            console.submit();
            e.consume();
        }
    }

    /**
     * Символ, набраний у панелі, потрапляє в командний рядок. Пробіл, «+», «-» і «*» на початку рядка
     * лишаються панелі: це виділення об'єктів (пробіл, сірі «+» і «−»).
     */
    private void typeToCommandLine(KeyEvent e) {
        String c = e.getCharacter();
        if (e.isControlDown() || e.isAltDown() || e.isMetaDown() || c.isEmpty()
                || Character.isISOControl(c.charAt(0)) || c.equals(KeyEvent.CHAR_UNDEFINED)) {
            return;
        }
        if (console.isEmpty() && " +-*".contains(c)) {
            return;
        }
        console.type(c);
        e.consume();
    }

    CommandConsole console() {
        return console;
    }

    /** Підсумок останньої дії в правій частині рядка стану. */
    public void showMessage(String text) {
        message.setText(text);
    }

    String message() {
        return message.getText();
    }

    // ------------------------------------------------------------------ стан з'єднання

    /** Показує стан з'єднання; після входу панелі відкривають диски або каталоги, де були до розриву. */
    public void showStatus(ConnectionStatus state, String user, String server) {
        boolean in = state == ConnectionStatus.AUTHENTICATED;
        connect.setDisable(state != ConnectionStatus.DISCONNECTED);
        disconnect.setDisable(state == ConnectionStatus.DISCONNECTED);
        panels.setDisable(!in);
        tools.setDisable(!in);
        functionKeys.setDisable(!in);
        console.commandLine().setDisable(!in);
        files.getItems().forEach(i -> i.setDisable(!in));
        bookmarkMenu.getItems().forEach(i -> i.setDisable(!in));
        if (in) {
            bookmarkItems();
        }
        if (!in) {
            message.setText("");
        }
        stage.setTitle(in ? AppInfo.NAME + " — " + user + "@" + server : AppInfo.NAME);
        status.setText(state.title() + (server != null ? ": " + server : "") + (in ? ", користувач " + user : ""));
        if (in) {
            start();
        }
    }

    private void start() {
        if (started && left.directory() != null) {
            left.refresh();
            right.refresh();
            left.loadDrives(null);
            right.loadDrives(null);
            return;
        }
        started = true;
        bookmarks.refresh(message -> { });
        left.loadDrives(drives -> {
            List<DriveInfo> ready = drives.stream().filter(DriveInfo::ready).toList();
            if (ready.isEmpty()) {
                return;
            }
            DriveInfo first = ready.stream().filter(d -> d.type() == DriveType.FIXED).findFirst().orElse(ready.getFirst());
            DriveInfo second = ready.stream().filter(d -> d != first && d.type() == DriveType.FIXED).findFirst()
                    .orElse(first);
            left.open(first.root(), null);
            right.open(second.root(), null);
            right.loadDrives(null);
            left.focus();
        });
    }
}
