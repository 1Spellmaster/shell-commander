package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.connection.ResponseHandler;
import io.github.spellmaster.shell.client.panel.Entry;
import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.client.panel.PanelModel;
import io.github.spellmaster.shell.client.panel.PanelSettings;
import io.github.spellmaster.shell.client.panel.SortKey;
import io.github.spellmaster.shell.common.model.DriveInfo;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.NameMask;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.DrivesResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.util.Callback;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Файлова панель (ФВ-02…06, 12): список дисків, рядок шляху, таблиця вмісту каталогу й підсумок.
 *
 * <p>Клавіші: Enter і подвійне клацання — відкрити каталог; Backspace — на рівень вище; Insert — виділити
 * й перейти нижче; Пробіл — виділити; Shift + стрілки — виділяти, рухаючись; Ctrl + клацання — виділити
 * рядок; Ctrl+A — виділити все; сірі «+» і «−» — виділити групу за маскою чи зняти виділення.
 * Виділення не залежить від курсора, тому стрілки його не скидають.
 */
public final class FilePanel extends BorderPane {

    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
    private static final PseudoClass MARKED = PseudoClass.getPseudoClass("marked");
    private static final PseudoClass HIDDEN = PseudoClass.getPseudoClass("hidden-file");

    private final Connection connection;
    private final PanelModel model = new PanelModel();
    private final ComboBox<DriveInfo> drives = new ComboBox<>();
    private final TextField path = new TextField();
    private final TableView<Entry> table = new TableView<>();
    private final Label summary = new Label();
    private final ZoneId zone = ZoneId.systemDefault();
    private final Consumer<FilePanel> onActivated;
    private BiConsumer<FilePanel, Boolean> onGroupMarking = (p, select) -> { };
    private long loading;
    /** Панель чекає на вміст каталогу: рядок підсумку показує «Завантаження…». */
    private boolean waiting;
    private final ReadOnlyStringWrapper shownDirectory = new ReadOnlyStringWrapper();
    private boolean syncingDrive;
    private boolean syncingSort;

    /**
     * @param name        назва панелі для читачів екрана («Ліва панель»)
     * @param onActivated викликається, коли панель стає активною (клацання, фокус)
     */
    public FilePanel(String name, Connection connection, Consumer<FilePanel> onActivated) {
        this.connection = connection;
        this.onActivated = onActivated;
        getStyleClass().add("file-panel");
        setAccessibleText(name);

        drives.setCellFactory(list -> new DriveCell(true));
        drives.setButtonCell(new DriveCell(false));
        drives.setOnShowing(e -> loadDrives(null));  // перелік оновлюється під час кожного відкриття (сценарій 1)
        drives.setOnAction(e -> {
            DriveInfo chosen = drives.getValue();
            if (!syncingDrive && chosen != null) {
                open(chosen.root(), null);
            }
        });
        drives.setFocusTraversable(false);
        drives.setPrefWidth(82);  // кнопка показує лише літеру, повний опис — у розкритому списку
        drives.setMinWidth(82);

        path.getStyleClass().add("path-field");
        path.setOnAction(e -> {
            String text = path.getText();
            if (!text.isBlank()) {
                request("cd " + quote(text), model.directory(), null);  // шлях, введений вручну, — і відносний
            }
            table.requestFocus();
        });
        HBox top = new HBox(4, drives, path);
        HBox.setHgrow(path, Priority.ALWAYS);
        top.setPadding(new Insets(2));
        setTop(top);

        buildTable();
        setCenter(table);
        summary.setPadding(new Insets(2, 4, 2, 4));
        setBottom(summary);

        focusWithinProperty().addListener((obs, was, now) -> {
            if (now) {
                onActivated.accept(this);
            }
        });
        addEventFilter(MouseEvent.MOUSE_PRESSED, e -> onActivated.accept(this));
        addEventFilter(KeyEvent.KEY_PRESSED, e -> onActivated.accept(this));  // з якою панеллю працюють, та й активна
    }

    // ------------------------------------------------------------------ таблиця

    private void buildTable() {
        table.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);  // виділення окреме від курсора
        table.setPlaceholder(new Label("Каталог порожній"));
        TableColumn<Entry, String> name = column(SortKey.NAME, e -> e.up() ? ".." : e.displayName(), 300);
        TableColumn<Entry, String> ext = column(SortKey.EXTENSION, e -> e.up() ? "" : e.info().extension(), 80);
        TableColumn<Entry, String> size = column(SortKey.SIZE, e -> e.up() ? ""
                : e.info().directory() ? "<Папка>" : Formats.bytes(e.info().size()), 110);
        TableColumn<Entry, String> date = column(SortKey.MODIFIED, e -> e.up() ? ""
                : Formats.date(e.info().modified(), zone), 130);
        size.setStyle("-fx-alignment: CENTER-RIGHT;");
        table.getColumns().setAll(List.of(name, ext, size, date));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        // сортування робить модель: каталоги перед файлами, «..» першим
        table.setSortPolicy(t -> {
            if (!syncingSort && !t.getSortOrder().isEmpty()) {
                TableColumn<Entry, ?> c = t.getSortOrder().getFirst();
                model.sortBy((SortKey) c.getUserData(), c.getSortType() == TableColumn.SortType.ASCENDING);
                showRows(currentName());
            }
            return true;
        });

        table.setRowFactory(t -> {
            TableRow<Entry> row = new TableRow<>() {
                @Override
                protected void updateItem(Entry entry, boolean empty) {
                    super.updateItem(entry, empty);
                    pseudoClassStateChanged(MARKED, !empty && entry != null && model.isMarked(entry));
                    pseudoClassStateChanged(HIDDEN, !empty && entry != null && entry.info().hidden());
                }
            };
            row.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
                if (row.isEmpty() || e.getButton() != MouseButton.PRIMARY) {
                    return;
                }
                if (e.isControlDown()) {  // Ctrl + клацання: виділити, курсор — на рядок
                    model.toggle(row.getItem());
                    table.getSelectionModel().select(row.getIndex());
                    table.requestFocus();
                    marksChanged();
                    e.consume();
                } else if (e.getClickCount() == 2) {
                    enter(row.getItem());
                    e.consume();
                }
            });
            return row;
        });
        table.addEventFilter(KeyEvent.KEY_PRESSED, this::key);
    }

    private TableColumn<Entry, String> column(SortKey key, Callback<Entry, String> text, double width) {
        TableColumn<Entry, String> c = new TableColumn<>(key.title());
        c.setUserData(key);
        c.setPrefWidth(width);
        c.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(text.call(cell.getValue())));
        return c;
    }

    private void key(KeyEvent e) {
        Entry current = table.getSelectionModel().getSelectedItem();
        KeyCode code = e.getCode();
        boolean handled = true;
        if (code == KeyCode.ENTER && current != null) {
            enter(current);
        } else if (code == KeyCode.BACK_SPACE) {
            up();
        } else if (code == KeyCode.INSERT && current != null) {
            model.toggle(current);
            move(1);
            marksChanged();
        } else if (code == KeyCode.SPACE && current != null) {
            model.toggle(current);
            marksChanged();
        } else if (e.isShiftDown() && (code == KeyCode.DOWN || code == KeyCode.UP) && current != null) {
            model.toggle(current);
            move(code == KeyCode.DOWN ? 1 : -1);
            marksChanged();
        } else if (e.isShortcutDown() && code == KeyCode.A) {
            model.markAll();
            marksChanged();
        } else if (code == KeyCode.ADD || code == KeyCode.SUBTRACT) {
            onGroupMarking.accept(this, code == KeyCode.ADD);
        } else {
            handled = false;
        }
        if (handled) {
            e.consume();
        }
    }

    private void move(int delta) {
        int next = Math.max(0, Math.min(table.getItems().size() - 1, table.getSelectionModel().getSelectedIndex() + delta));
        table.getSelectionModel().select(next);
        table.scrollTo(Math.max(0, next - 5));
    }

    private void enter(Entry entry) {
        if (entry.up()) {
            up();
        } else if (entry.info().directory()) {
            open(entry.info().path(), null);
        }
    }

    private void marksChanged() {
        table.refresh();
        showSummary();
    }

    // ------------------------------------------------------------------ навігація (ФВ-03, ФВ-04)

    /**
     * Відкриває каталог.
     *
     * @param select ім'я, на яке поставити курсор (наприклад, каталог, з якого щойно вийшли), або {@code null}
     */
    public void open(String directory, String select) {
        request("dir " + quote(directory), null, select);
    }

    /** На рівень вище; курсор стає на каталог, з якого вийшли. */
    public void up() {
        String parent = model.parent();
        if (parent != null) {
            String from = model.directory();
            open(parent, from.substring(from.lastIndexOf('\\') + 1));
        }
    }

    /** Оновлює вміст, зберігаючи курсор і виділення (Ctrl+R). */
    public void refresh() {
        refresh(null);
    }

    /**
     * Оновлює вміст, зберігаючи виділення.
     *
     * @param select ім'я, на яке поставити курсор (наприклад, щойно створений каталог); {@code null} — лишити
     *               курсор, де був
     */
    public void refresh(String select) {
        if (model.directory() != null) {
            open(model.directory(), select != null ? select : currentName());
        }
    }

    private void request(String command, String directory, String select) {
        List<FileInfo> parts = new ArrayList<>();
        try {
            long id = connection.send(command, directory, new ResponseHandler() {
                @Override
                public void onMessage(ServerMessage message) {
                    if (loading != message.requestId()) {
                        return;  // відповідь на попередній перехід, який користувач уже змінив
                    }
                    if (message instanceof DirectoryResponse d) {
                        parts.addAll(d.entries());
                        if (!d.more()) {
                            loaded(d.path(), d.parent(), parts, select);
                        }
                    } else if (message instanceof ErrorResponse error) {
                        failed(error.message());
                    }
                }

                @Override
                public void onConnectionLost(String reason) {
                    waiting = false;
                    summary.setText(reason);
                }
            });
            loading = id;
            waiting = true;
            summary.setText("Завантаження…");
        } catch (ConnectionException e) {
            summary.setText(e.getMessage());
        }
    }

    private void loaded(String directory, String parent, List<FileInfo> entries, String select) {
        waiting = false;
        model.show(directory, parent, entries);
        shownDirectory.set(directory);
        showPath(directory);
        syncDrive(directory);
        showRows(select);
    }

    /** Помилка переходу (наприклад, диск недоступний): панель лишається, де була (сценарій 1). */
    private void failed(String message) {
        waiting = false;
        showPath(model.directory() == null ? "" : model.directory());
        syncDrive(model.directory());
        showSummary();
        Alert alert = new Alert(Alert.AlertType.ERROR, message);
        alert.setHeaderText(null);
        alert.setTitle("Помилка");
        if (getScene() != null) {
            alert.initOwner(getScene().getWindow());
        }
        alert.showAndWait();
        table.requestFocus();
    }

    /** Довгий шлях видно з кінця: поточний каталог важливіший за диск. */
    private void showPath(String directory) {
        path.setText(directory);
        path.end();
    }

    private void showRows(String select) {
        String keep = select != null ? select : currentName();
        syncingSort = true;
        try {
            table.getItems().setAll(model.rows());
            TableColumn<Entry, ?> sorted = table.getColumns().stream()
                    .filter(c -> c.getUserData() == model.settings().getSortKey()).findFirst().orElseThrow();
            sorted.setSortType(model.settings().isAscending() ? TableColumn.SortType.ASCENDING
                    : TableColumn.SortType.DESCENDING);
            table.getSortOrder().setAll(List.of(sorted));
        } finally {
            syncingSort = false;
        }
        int index = 0;
        if (keep != null) {
            for (int i = 0; i < table.getItems().size(); i++) {
                Entry e = table.getItems().get(i);
                if (!e.up() && e.info().name().equalsIgnoreCase(keep)) {
                    index = i;
                    break;
                }
            }
        }
        if (!table.getItems().isEmpty()) {
            table.getSelectionModel().select(index);
            table.scrollTo(Math.max(0, index - 5));
        }
        showSummary();
    }

    private String currentName() {
        Entry e = table.getSelectionModel().getSelectedItem();
        return e == null || e.up() ? null : e.info().name();
    }

    private void showSummary() {
        PanelModel.Summary s = model.summary();
        String text = "Каталогів: " + s.directories() + ", файлів: " + s.files();
        if (s.markedCount() > 0) {
            text += " · виділено " + s.markedCount() + " (" + Formats.human(s.markedBytes()) + ")";
        }
        DriveInfo drive = drives.getValue();
        if (drive != null && drive.ready()) {
            text += " · вільно " + Formats.human(drive.freeSpace()) + " з " + Formats.human(drive.totalSpace());
        }
        summary.setText(text);
    }

    /** Отримує перелік дисків; {@code then} викликається з ним після отримання (або не викликається). */
    public void loadDrives(Consumer<List<DriveInfo>> then) {
        try {
            connection.send("drives", null, message -> {
                if (message instanceof DrivesResponse r) {
                    syncingDrive = true;
                    try {
                        drives.getItems().setAll(r.drives());
                    } finally {
                        syncingDrive = false;
                    }
                    syncDrive(model.directory());
                    if (!waiting && model.directory() != null) {
                        showSummary();  // вміст каталогу міг надійти раніше за диски: тепер видно й вільне місце
                    }
                    if (then != null) {
                        then.accept(r.drives());
                    }
                }
            });
        } catch (ConnectionException e) {
            summary.setText(e.getMessage());
        }
    }

    private void syncDrive(String directory) {
        if (directory == null) {
            return;
        }
        String lower = directory.toLowerCase(Locale.ROOT);
        DriveInfo match = drives.getItems().stream()
                .filter(d -> lower.startsWith(d.root().toLowerCase(Locale.ROOT))).findFirst().orElse(null);
        syncingDrive = true;
        try {
            drives.setValue(match);
        } finally {
            syncingDrive = false;
        }
    }

    /** Відкриває список дисків (Alt+F1, Alt+F2). */
    public void showDrives() {
        onActivated.accept(this);
        drives.show();
    }

    // ------------------------------------------------------------------ для головного вікна

    /** Копія налаштувань (шаблон Prototype). */
    public PanelSettings settingsCopy() {
        return model.snapshot();
    }

    /** Застосовує налаштування іншої панелі: відкриває той самий каталог з тим самим сортуванням. */
    public void apply(PanelSettings settings) {
        model.applyView(settings);
        if (settings.getDirectory() != null) {
            open(settings.getDirectory(), null);
        } else {
            showRows(null);
        }
    }

    public PanelSettings settings() {
        return model.settings();
    }

    public void sortBy(SortKey key) {
        boolean ascending = model.settings().getSortKey() != key || !model.settings().isAscending();
        model.sortBy(key, ascending);
        showRows(currentName());
    }

    public void setShowHidden(boolean show) {
        model.setShowHidden(show);
        showRows(currentName());
    }

    /** Виділяє або знімає виділення за маскою (ФВ-06). */
    public int markByMask(NameMask mask, boolean select) {
        int changed = model.markByMask(mask, select, false);
        marksChanged();
        return changed;
    }

    public void clearMarks() {
        model.clearMarks();
        marksChanged();
    }

    /** Що обробляти: виділені об'єкти, а якщо їх немає — об'єкт під курсором. */
    public List<FileInfo> chosen() {
        List<FileInfo> marked = model.marked();
        if (!marked.isEmpty()) {
            return marked;
        }
        FileInfo current = cursor();
        return current == null ? List.of() : List.of(current);
    }

    /** Об'єкт під курсором або {@code null} (курсор на «..» чи каталог порожній). */
    public FileInfo cursor() {
        Entry current = table.getSelectionModel().getSelectedItem();
        return current == null || current.up() ? null : current.info();
    }

    /**
     * Куди поставити курсор, коли об'єкти {@code leaving} зникнуть із панелі (видалення, переміщення):
     * на найближчий наступний рядок, що лишається, а якщо такого немає — на попередній.
     *
     * @return ім'я такого об'єкта або {@code null}
     */
    public String nameAfter(Set<String> leaving) {
        List<Entry> rows = table.getItems();
        int from = Math.max(0, table.getSelectionModel().getSelectedIndex());
        for (int i = from; i < rows.size(); i++) {
            if (!rows.get(i).up() && !leaving.contains(rows.get(i).info().name())) {
                return rows.get(i).info().name();
            }
        }
        for (int i = Math.min(from, rows.size()) - 1; i >= 0; i--) {
            if (!rows.get(i).up() && !leaving.contains(rows.get(i).info().name())) {
                return rows.get(i).info().name();
            }
        }
        return null;
    }

    public String directory() {
        return model.directory();
    }

    /** Каталог, який показує панель; змінюється після кожного переходу. */
    public ReadOnlyStringProperty directoryProperty() {
        return shownDirectory.getReadOnlyProperty();
    }

    /**
     * Показує каталог, отриманий іншим запитом (команда {@code cd} у командному рядку). Перехід, який панель
     * ще завантажує, після цього скасовується: інакше його відповідь замінила б щойно показаний каталог.
     */
    public void show(String directory, String parent, List<FileInfo> entries) {
        loading = 0;
        loaded(directory, parent, entries, null);
    }

    public void setActive(boolean active) {
        pseudoClassStateChanged(ACTIVE, active);
    }

    public void focus() {
        table.requestFocus();
    }

    /** Обробник сірих «+» (виділити, {@code true}) і «−» (зняти): головне вікно запитує маску. */
    public void setOnGroupMarking(BiConsumer<FilePanel, Boolean> handler) {
        this.onGroupMarking = handler;
    }

    PanelModel model() {
        return model;
    }

    TableView<Entry> table() {
        return table;
    }

    /** Шлях у лапках для команди: лапки охоплюють увесь аргумент, а в іменах Windows їх не буває. */
    static String quote(String path) {
        return "\"" + path + "\"";
    }

    /** Рядок списку дисків: у розкритому списку — повний опис, на кнопці — лише літера. */
    private static final class DriveCell extends ListCell<DriveInfo> {
        private final boolean full;

        DriveCell(boolean full) {
            this.full = full;
        }

        @Override
        protected void updateItem(DriveInfo drive, boolean empty) {
            super.updateItem(drive, empty);
            // недоступний диск теж можна обрати: сервер пояснить, чому його не відкрити (сценарій 1)
            setText(empty || drive == null ? null : full ? Formats.drive(drive) : Formats.driveLetter(drive));
        }
    }
}
