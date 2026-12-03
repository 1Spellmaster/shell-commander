package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.operation.CommandText;
import io.github.spellmaster.shell.client.operation.OperationTracker;
import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.client.search.SearchForm;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.SearchCriteria;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.util.StringConverter;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Objects;

/**
 * Вікно пошуку (Alt+F7, ФВ-11): маска, каталог, підкаталоги, межі розміру й дати зміни. Перевірка умов
 * (мінімальний розмір не більший за максимальний тощо) — до надсилання. Результати доповнюються в міру
 * надходження; «Зупинити» скасовує пошук, лишаючи знайдене; «Перейти» відкриває в активній панелі
 * каталог знайденого об'єкта з курсором на ньому.
 *
 * <p>Пошук формує команду {@code find} мовою оболонки (вона з'являється у виводі командного рядка).
 * Умови останнього пошуку зберігаються, і повторний пошук будується з їхньої копії
 * ({@link SearchForm}, шаблон Prototype).
 */
final class SearchWindow {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd.MM.uuuu")
            .withResolverStyle(ResolverStyle.STRICT);

    private final MainWindow window;
    private final Connection connection;
    private final CommandConsole console;
    private final ZoneId zone = ZoneId.systemDefault();

    private final Stage stage = new Stage();
    private final TextField mask = new TextField();
    private final TextField directory = new TextField();
    private final CheckBox recursive = new CheckBox("Шукати й у підкаталогах");
    private final TextField minSize = sizeField();
    private final TextField maxSize = sizeField();
    private final ComboBox<SearchForm.Unit> minUnit = unitBox();
    private final ComboBox<SearchForm.Unit> maxUnit = unitBox();
    private final DatePicker from = datePicker();
    private final DatePicker to = datePicker();
    private final Label error = new Label();
    private final Label status = new Label("Задайте умови й натисніть «Шукати»");
    private final ProgressBar bar = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
    private final TableView<FileInfo> results = new TableView<>();
    private final Button search = new Button("Шукати");
    private final Button stop = new Button("Зупинити");
    private final Button go = new Button("Перейти");

    /** Критерії останнього запущеного пошуку — прототип для наступного; {@code null}, доки пошуку не було. */
    private SearchCriteria last;
    private OperationTracker tracker;

    SearchWindow(MainWindow window, Connection connection, CommandConsole console) {
        this.window = window;
        this.connection = connection;
        this.console = console;
        stage.initOwner(window.stage());
        stage.initModality(Modality.NONE);
        stage.setTitle("Пошук файлів");
        stage.setScene(new Scene(layout(), 820, 620));
        stage.getScene().getStylesheets().addAll(window.stage().getScene().getStylesheets());
        stage.setOnHidden(e -> stopSearch());  // закрите вікно не шукає далі
        running(false);
    }

    // ------------------------------------------------------------------ побудова

    private VBox layout() {
        mask.setPromptText("*.txt;*.docx");
        mask.setTooltip(new Tooltip("* — будь-які символи, ? — один символ; кілька масок — через «;»"));
        Button here = new Button("Каталог панелі");
        here.setTooltip(new Tooltip("Каталог активної панелі"));
        here.setOnAction(e -> directory.setText(Objects.requireNonNullElse(window.active().directory(), "")));

        GridPane grid = new GridPane(8, 6);
        ColumnConstraints labels = new ColumnConstraints();
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        grid.getColumnConstraints().setAll(labels, fields);
        HBox where = group(directory, here);
        HBox.setHgrow(directory, Priority.ALWAYS);
        Label dates = new Label("Дати — за часом сервера, межі включно");
        dates.getStyleClass().add("hint");
        grid.addRow(0, new Label("Ім’я (маска):"), mask);
        grid.addRow(1, new Label("Шукати в:"), where);
        grid.add(recursive, 1, 2);
        grid.addRow(3, new Label("Розмір від:"), group(minSize, minUnit, new Label("до:"), maxSize, maxUnit));
        grid.addRow(4, new Label("Змінено з:"), group(from, new Label("по:"), to));
        grid.add(dates, 1, 5);

        error.getStyleClass().add("form-error");
        error.setWrapText(true);
        error.setManaged(false);
        error.setVisible(false);

        search.setDefaultButton(true);
        search.setOnAction(e -> startSearch());
        stop.setOnAction(e -> stopSearch());
        Button reset = new Button("Нові умови");
        reset.setTooltip(new Tooltip("Очистити умови; шукати в каталозі активної панелі"));
        reset.setOnAction(e -> fill(defaults()));
        HBox actions = new HBox(8, search, stop, reset);

        buildResults();
        go.setOnAction(e -> goToSelected());
        Button close = new Button("Закрити");
        close.setCancelButton(true);
        close.setOnAction(e -> stage.hide());
        bar.setPrefWidth(140);
        bar.managedProperty().bind(bar.visibleProperty());  // без пошуку статус стоїть з краю
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox bottom = new HBox(8, bar, status, gap, go, close);
        bottom.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(10, grid, error, actions, results, bottom);
        VBox.setVgrow(results, Priority.ALWAYS);
        root.setPadding(new Insets(12));
        return root;
    }

    private static HBox group(javafx.scene.Node... nodes) {
        HBox box = new HBox(6, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        return box;
    }

    private void buildResults() {
        TableColumn<FileInfo, String> name = column("Ім’я", FileInfo::name, 220);
        TableColumn<FileInfo, String> where = column("Каталог", f -> parent(f.path()), 330);
        TableColumn<FileInfo, String> size = column("Розмір", f -> f.directory() ? "<Папка>" : Formats.bytes(f.size()), 110);
        size.setStyle("-fx-alignment: CENTER-RIGHT;");
        TableColumn<FileInfo, String> date = column("Дата зміни", f -> Formats.date(f.modified(), zone), 130);
        results.getColumns().setAll(List.of(name, where, size, date));
        results.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        results.setPlaceholder(new Label("Результатів поки немає"));
        results.setRowFactory(t -> {
            TableRow<FileInfo> row = new TableRow<>() {
                @Override
                protected void updateItem(FileInfo f, boolean empty) {
                    super.updateItem(f, empty);
                    setTooltip(empty || f == null ? null : new Tooltip(f.path()));  // довгі шляхи
                }
            };
            row.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !row.isEmpty()) {
                    goToSelected();
                }
            });
            return row;
        });
        results.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                goToSelected();
                e.consume();
            }
        });
        go.disableProperty().bind(results.getSelectionModel().selectedItemProperty().isNull());
    }

    private static TableColumn<FileInfo, String> column(String title, java.util.function.Function<FileInfo, String> text,
                                                        double width) {
        TableColumn<FileInfo, String> c = new TableColumn<>(title);
        c.setCellValueFactory(cell -> new ReadOnlyStringWrapper(text.apply(cell.getValue())));
        c.setPrefWidth(width);
        return c;
    }

    private static TextField sizeField() {
        TextField f = new TextField();
        f.setPrefColumnCount(7);
        f.setMaxWidth(Region.USE_PREF_SIZE);
        f.setPromptText("без межі");
        return f;
    }

    private static ComboBox<SearchForm.Unit> unitBox() {
        ComboBox<SearchForm.Unit> box = new ComboBox<>();
        box.getItems().setAll(SearchForm.Unit.values());
        box.setValue(SearchForm.Unit.KB);
        return box;
    }

    private static DatePicker datePicker() {
        DatePicker p = new DatePicker();
        p.setPromptText("дд.мм.рррр");
        p.setPrefWidth(140);
        p.setMaxWidth(Region.USE_PREF_SIZE);
        p.setConverter(new StringConverter<>() {
            @Override
            public String toString(LocalDate date) {
                return date == null ? "" : DATE.format(date);
            }

            @Override
            public LocalDate fromString(String text) {
                return text == null || text.isBlank() ? null : LocalDate.parse(text.strip(), DATE);
            }
        });
        return p;
    }

    // ------------------------------------------------------------------ показ

    /** Alt+F7. Уперше — умови за замовчуванням і каталог активної панелі; далі — умови, як їх залишили. */
    void show() {
        if (!stage.isShowing() && last == null && directory.getText().isEmpty()) {
            fill(defaults());
        }
        stage.show();
        stage.toFront();
        Platform.runLater(() -> {
            mask.requestFocus();
            mask.selectAll();
        });
    }

    Stage stage() {
        return stage;
    }

    TableView<FileInfo> results() {
        return results;
    }

    SearchCriteria last() {
        return last == null ? null : last.copy();
    }

    private SearchCriteria defaults() {
        SearchCriteria c = new SearchCriteria();
        c.setStartDirectory(Objects.requireNonNullElse(window.active().directory(), ""));
        return c;
    }

    private void fill(SearchCriteria c) {
        SearchForm.Values v = SearchForm.values(c);
        mask.setText(v.mask());
        directory.setText(v.directory());
        recursive.setSelected(v.recursive());
        minSize.setText(v.min().text());
        minUnit.setValue(v.min().unit());
        maxSize.setText(v.max().text());
        maxUnit.setValue(v.max().unit());
        from.setValue(v.from());
        to.setValue(v.to());
        showError(null);
    }

    // ------------------------------------------------------------------ пошук

    private void startSearch() {
        if (tracker != null && !tracker.isFinished()) {
            return;
        }
        SearchCriteria criteria;
        String command;
        try {
            SearchForm.Values values = new SearchForm.Values(mask.getText(), directory.getText(), recursive.isSelected(),
                    new SearchForm.Size(minSize.getText(), minUnit.getValue()),
                    new SearchForm.Size(maxSize.getText(), maxUnit.getValue()),
                    date(from, "Початкова"), date(to, "Кінцева"));
            // Prototype: змінюється копія останніх умов, а не вони самі
            criteria = SearchForm.criteria(last != null ? last : new SearchCriteria(), values);
            command = CommandText.find(criteria);
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        showError(null);
        results.getItems().clear();
        String base = window.active().directory();
        console.echo(base, command);
        Run run = new Run();
        try {
            tracker = OperationTracker.start(connection, command, base, run);
        } catch (ConnectionException e) {
            showError(e.getMessage());
            console.error(e.getMessage());
            return;
        }
        run.tracker = tracker;
        last = criteria;
        running(true);
        status.setText("Пошук…");
    }

    /** Дата з поля: введений, але ще не підтверджений текст теж враховується. */
    private static LocalDate date(DatePicker picker, String which) {
        String text = picker.getEditor().getText();
        try {
            LocalDate value = picker.getConverter().fromString(text);
            picker.setValue(value);
            return value;
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(which + " дата «" + text.strip() + "» некоректна (формат дд.мм.рррр)");
        }
    }

    private void stopSearch() {
        if (tracker != null && tracker.cancel()) {
            stop.setDisable(true);
            status.setText("Зупинення… знайдено " + results.getItems().size());
        }
    }

    private void running(boolean on) {
        search.setDisable(on);
        stop.setDisable(!on);
        bar.setVisible(on);
    }

    private void showError(String message) {
        error.setText(message == null ? "" : message);
        error.setVisible(message != null);
        error.setManaged(message != null);
    }

    /** Відповіді на один запуск пошуку; запізнілі відповіді попереднього запуску не змішуються з новим. */
    private final class Run implements OperationTracker.View {
        private OperationTracker tracker;

        /** Відповіді надходять уже після запуску, тож {@code tracker} задано. */
        private boolean current() {
            return tracker == SearchWindow.this.tracker;
        }

        @Override
        public void found(List<FileInfo> part) {
            if (current()) {
                results.getItems().addAll(part);
                if (!tracker.isCancelling()) {
                    status.setText("Пошук… знайдено " + results.getItems().size());
                }
            }
        }

        @Override
        public void conflict(ConflictResponse conflict, OperationTracker.Question question) {
            question.cancel();  // пошук нічого не записує, тож конфліктів імен не має
        }

        @Override
        public void failure(Failure failure, OperationTracker.Question question) {
            question.proceed(true);  // недоступні каталоги пошук лише рахує
        }

        @Override
        public void finished(OperationTracker.Result result) {
            if (!current()) {
                return;
            }
            running(false);
            String message = result.message() != null ? result.message() : result.state().title();
            if (result.rejected() || result.state() == OperationState.FAILED) {
                showError(message);
                status.setText("Пошук не виконано");
                console.error(message);
            } else {
                status.setText(message);
                console.print(message);
            }
        }

        @Override
        public void connectionLost(String reason) {
            if (current()) {
                running(false);
                status.setText(reason);
            }
        }
    }

    // ------------------------------------------------------------------ перехід

    /** «Перейти»: каталог знайденого об'єкта — в активну панель, курсор — на об'єкт. */
    private void goToSelected() {
        FileInfo f = results.getSelectionModel().getSelectedItem();
        if (f == null) {
            return;
        }
        String parent = parent(f.path());
        if (parent.isEmpty()) {
            return;
        }
        FilePanel panel = window.active();
        panel.open(parent, f.name());
        stage.hide();
        window.stage().toFront();
        panel.focus();
    }

    /** Каталог, у якому лежить об'єкт: {@code D:\a\b.txt → D:\a}, {@code D:\b.txt → D:\}. */
    static String parent(String path) {
        int slash = path.lastIndexOf('\\');
        if (slash < 0) {
            return "";
        }
        String parent = path.substring(0, slash);
        return parent.endsWith(":") ? parent + "\\" : parent;
    }
}
