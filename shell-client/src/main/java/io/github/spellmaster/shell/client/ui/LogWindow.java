package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.connection.ResponseHandler;
import io.github.spellmaster.shell.client.operation.CommandText;
import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.common.model.LogEntry;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.LogResponse;
import io.github.spellmaster.shell.common.protocol.message.ServerMessage;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Журнал операцій (ФВ-14): записи поточного користувача від найновішого з фільтрами за датою
 * (межі включно, за часом сервера) і типом операції. Фільтри формують команду {@code log} мовою оболонки.
 * Якщо вікно відкрите, після кожної операції журнал оновлюється сам.
 */
final class LogWindow {

    /** Скільки записів показувати за раз; більше сервер не віддає. */
    static final List<Integer> LIMITS = List.of(100, 500, 1000, 5000);
    private static final PseudoClass FAILED = PseudoClass.getPseudoClass("failed");

    private final MainWindow window;
    private final Connection connection;
    private final CommandConsole console;
    private final ZoneId zone = ZoneId.systemDefault();

    private final Stage stage = new Stage();
    private final DatePicker from = DateFields.create();
    private final DatePicker to = DateFields.create();
    private final Map<OperationType, CheckBox> types = new EnumMap<>(OperationType.class);
    private final ComboBox<Integer> limit = new ComboBox<>();
    private final Label error = new Label();
    private final Label status = new Label();
    private final TableView<LogEntry> table = new TableView<>();
    private long loading;

    LogWindow(MainWindow window, Connection connection, CommandConsole console) {
        this.window = window;
        this.connection = connection;
        this.console = console;
        stage.initOwner(window.stage());
        stage.initModality(Modality.NONE);
        stage.setTitle("Журнал операцій");
        stage.setScene(new Scene(layout(), 1000, 600));
        stage.getScene().getStylesheets().addAll(window.stage().getScene().getStylesheets());
    }

    // ------------------------------------------------------------------ побудова

    private VBox layout() {
        FlowPane checks = new FlowPane(12, 4);
        for (OperationType t : OperationType.values()) {
            CheckBox box = new CheckBox(t.title());
            box.setSelected(true);
            types.put(t, box);
            checks.getChildren().add(box);
        }
        limit.getItems().setAll(LIMITS);
        limit.setValue(1000);

        Button show = new Button("Показати");
        show.setDefaultButton(true);
        show.setOnAction(e -> load(true));
        Button today = new Button("Сьогодні");
        today.setOnAction(e -> {
            from.setValue(LocalDate.now());
            to.setValue(LocalDate.now());
            load(true);
        });
        Button week = new Button("7 днів");
        week.setOnAction(e -> {
            from.setValue(LocalDate.now().minusDays(6));
            to.setValue(null);
            load(true);
        });
        Button reset = new Button("Усі");
        reset.setTooltip(new Tooltip("Без обмежень за датою й типом"));
        reset.setOnAction(e -> {
            from.setValue(null);
            to.setValue(null);
            types.values().forEach(b -> b.setSelected(true));
            load(true);
        });

        HBox dates = new HBox(6, new Label("З:"), from, new Label("по:"), to, today, week, reset);
        dates.setAlignment(Pos.CENTER_LEFT);
        Label zoneHint = new Label("Дати — за часом сервера, межі включно");
        zoneHint.getStyleClass().add("hint");
        HBox kinds = new HBox(6, new Label("Операції:"), checks);
        kinds.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(checks, Priority.ALWAYS);
        HBox actions = new HBox(6, new Label("Не більше:"), limit, new Label("записів"), show);
        actions.setAlignment(Pos.CENTER_LEFT);

        error.getStyleClass().add("form-error");
        error.managedProperty().bind(error.visibleProperty());
        error.setVisible(false);

        buildTable();
        Button close = new Button("Закрити");
        close.setCancelButton(true);
        close.setOnAction(e -> stage.hide());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox bottom = new HBox(8, status, gap, close);
        bottom.setAlignment(Pos.CENTER_LEFT);

        VBox root = new VBox(8, dates, zoneHint, kinds, actions, error, table, bottom);
        VBox.setVgrow(table, Priority.ALWAYS);
        root.setPadding(new Insets(12));
        return root;
    }

    private void buildTable() {
        table.getColumns().setAll(List.of(
                column("Час", e -> Formats.date(e.time(), zone), 120),
                column("Операція", e -> e.operation().title(), 130),
                column("Результат", e -> e.result().title(), 150),
                column("Джерело", e -> Objects.requireNonNullElse(e.source(), ""), 230),
                column("Призначення", e -> Objects.requireNonNullElse(e.target(), ""), 170),
                column("Подробиці", e -> Objects.requireNonNullElse(e.details(), ""), 200)));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label("Записів немає"));
        table.setRowFactory(t -> new TableRow<>() {
            @Override
            protected void updateItem(LogEntry e, boolean empty) {
                super.updateItem(e, empty);
                pseudoClassStateChanged(FAILED, !empty && e != null && e.result() == OperationState.FAILED);
                setTooltip(empty || e == null ? null : new Tooltip(details(e)));
            }
        });
    }

    private static TableColumn<LogEntry, String> column(String title, Function<LogEntry, String> text, double width) {
        TableColumn<LogEntry, String> c = new TableColumn<>(title);
        c.setCellValueFactory(cell -> new ReadOnlyStringWrapper(text.apply(cell.getValue())));
        c.setPrefWidth(width);
        return c;
    }

    /** Повний запис для підказки: шляхи бувають довгими. */
    private String details(LogEntry e) {
        StringBuilder sb = new StringBuilder(Formats.date(e.time(), zone)).append("  ").append(e.login()).append('\n')
                .append(e.operation().title()).append(" — ").append(e.result().title());
        if (e.source() != null) {
            sb.append("\nДжерело: ").append(e.source());
        }
        if (e.target() != null) {
            sb.append("\nПризначення: ").append(e.target());
        }
        if (e.details() != null) {
            sb.append('\n').append(e.details());
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ показ

    /** Відкриває вікно й одразу показує журнал за поточними фільтрами. */
    void show() {
        stage.show();
        stage.toFront();
        load(true);
    }

    /** Після операції журнал поповнився: відкрите вікно оновлюється. */
    void operationFinished() {
        if (stage.isShowing()) {
            load(false);
        }
    }

    Stage stage() {
        return stage;
    }

    TableView<LogEntry> table() {
        return table;
    }

    /** @param echo показати команду у виводі командного рядка (не для оновлення після операції) */
    void load(boolean echo) {
        String command;
        try {
            LocalDate start = DateFields.value(from, "Початкова");
            LocalDate end = DateFields.value(to, "Кінцева");
            if (start != null && end != null && start.isAfter(end)) {
                throw new IllegalArgumentException("Початкова дата пізніша за кінцеву");
            }
            Set<OperationType> chosen = EnumSet.noneOf(OperationType.class);
            types.forEach((t, box) -> {
                if (box.isSelected()) {
                    chosen.add(t);
                }
            });
            command = CommandText.log(start, end, chosen, limit.getValue());
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        showError(null);
        if (echo) {
            console.echo(window.active().directory(), command);
        }
        int max = limit.getValue();
        try {
            loading = connection.send(command, null, new ResponseHandler() {
                @Override
                public void onMessage(ServerMessage message) {
                    if (message.requestId() != loading) {
                        return;  // відповідь на попередній запит, умови вже змінилися
                    }
                    if (message instanceof LogResponse r) {
                        table.getItems().setAll(r.entries());
                        status.setText(r.entries().size() >= max
                                ? "Показано " + r.entries().size() + " найновіших записів — звузьте період, щоб побачити старіші"
                                : "Записів: " + r.entries().size());
                        if (echo) {
                            console.print("Записів журналу: " + r.entries().size());
                        }
                    } else if (message instanceof ErrorResponse e) {
                        showError(e.message());
                        console.error(e.message());
                    }
                }

                @Override
                public void onConnectionLost(String reason) {
                    status.setText(reason);
                }
            });
            status.setText("Завантаження…");
        } catch (ConnectionException e) {
            showError(e.getMessage());
        }
    }

    private void showError(String message) {
        error.setText(message == null ? "" : message);
        error.setVisible(message != null);
    }
}
