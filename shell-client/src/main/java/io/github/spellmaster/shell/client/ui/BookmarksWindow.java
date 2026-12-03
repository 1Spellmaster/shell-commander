package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.common.model.Bookmark;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.util.List;

/**
 * Керування закладками (Ctrl+B, ФВ-15): перелік «назва — каталог», «Перейти» (Enter, подвійне клацання)
 * відкриває каталог в активній панелі, «Додати» — закладку на каталог активної панелі, «Видалити» —
 * після підтвердження.
 */
final class BookmarksWindow {

    private final MainWindow window;
    private final Bookmarks bookmarks;
    private final Stage stage = new Stage();
    private final TableView<Bookmark> table = new TableView<>();
    private final Label error = new Label();

    BookmarksWindow(MainWindow window, Bookmarks bookmarks) {
        this.window = window;
        this.bookmarks = bookmarks;
        stage.initOwner(window.stage());
        stage.initModality(Modality.NONE);
        stage.setTitle("Закладки");
        stage.setScene(new Scene(layout(), 680, 420));
        stage.getScene().getStylesheets().addAll(window.stage().getScene().getStylesheets());
    }

    private VBox layout() {
        TableColumn<Bookmark, String> name = new TableColumn<>("Назва");
        name.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().name()));
        name.setPrefWidth(180);
        TableColumn<Bookmark, String> path = new TableColumn<>("Каталог");
        path.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().path()));
        path.setPrefWidth(440);
        table.getColumns().setAll(List.of(name, path));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setItems(bookmarks.list());
        table.setPlaceholder(new Label("Закладок ще немає. «Додати» запам’ятає каталог активної панелі."));
        table.setRowFactory(t -> {
            TableRow<Bookmark> row = new TableRow<>();
            row.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && !row.isEmpty()) {
                    go();
                }
            });
            return row;
        });
        table.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ENTER) {
                go();
                e.consume();
            } else if (e.getCode() == KeyCode.DELETE) {
                delete();
                e.consume();
            }
        });

        Button go = new Button("Перейти");
        go.setOnAction(e -> go());
        Button add = new Button("Додати поточний каталог…");
        add.setOnAction(e -> add());
        Button delete = new Button("Видалити");
        delete.setOnAction(e -> delete());
        go.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        delete.disableProperty().bind(table.getSelectionModel().selectedItemProperty().isNull());
        Button close = new Button("Закрити");
        close.setCancelButton(true);
        close.setOnAction(e -> stage.hide());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox buttons = new HBox(8, go, add, delete, gap, close);
        buttons.setAlignment(Pos.CENTER_LEFT);

        error.getStyleClass().add("form-error");
        error.setWrapText(true);
        error.managedProperty().bind(error.visibleProperty());
        error.setVisible(false);

        VBox root = new VBox(8, table, error, buttons);
        VBox.setVgrow(table, Priority.ALWAYS);
        root.setPadding(new Insets(12));
        return root;
    }

    /** Відкриває вікно з актуальним переліком. */
    void show() {
        showError(null);
        bookmarks.refresh(this::showError);
        stage.show();
        stage.toFront();
        table.requestFocus();
        if (table.getSelectionModel().isEmpty() && !table.getItems().isEmpty()) {
            table.getSelectionModel().selectFirst();
        }
    }

    Stage stage() {
        return stage;
    }

    TableView<Bookmark> table() {
        return table;
    }

    private void go() {
        Bookmark b = table.getSelectionModel().getSelectedItem();
        if (b == null) {
            return;
        }
        showError(null);
        bookmarks.go(b, this::showError);
        stage.hide();  // як «Перейти» в пошуку: робота триває в панелі
        window.stage().toFront();
    }

    private void add() {
        showError(null);
        window.addBookmark(stage, this::showError);
    }

    private void delete() {
        Bookmark b = table.getSelectionModel().getSelectedItem();
        if (b != null && OperationDialogs.confirm(stage, "Закладки", "Видалити закладку «" + b.name() + "»?",
                "Каталог «" + b.path() + "» не видаляється — лише закладка на нього.", "Видалити")) {
            showError(null);
            bookmarks.delete(b, this::showError);
        }
    }

    private void showError(String message) {
        error.setText(message == null ? "" : message);
        error.setVisible(message != null);
        if (message != null && !stage.isShowing()) {
            OperationDialogs.error(window.stage(), "Закладки", message);  // помилка переходу після закриття вікна
        }
    }
}
