package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.console.CommandHistory;
import io.github.spellmaster.shell.client.console.ConsoleFormat;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.stage.Window;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Командний рядок (ФВ-13): запрошення з поточним каталогом активної панелі, поле введення й вивід.
 * Enter виконує команду, ↑ і ↓ гортають історію, Alt+F8 показує її списком, Esc очищує рядок
 * і повертає фокус панелі.
 */
final class CommandConsole {

    /** Найбільший обсяг виводу; найстаріше відкидається. */
    static final int MAX_OUTPUT = 400_000;

    private final Label prompt = new Label(ConsoleFormat.prompt(null));
    private final TextField input = new TextField();
    private final TextArea output = new TextArea();
    private final HBox line;
    private final CommandHistory history = new CommandHistory();
    private final Consumer<String> onCommand;
    private Runnable onEscape = () -> { };

    /** @param onCommand виконує введену команду (вона вже в історії) */
    CommandConsole(Consumer<String> onCommand) {
        this.onCommand = onCommand;
        output.setEditable(false);
        output.setWrapText(false);
        output.getStyleClass().add("console-output");
        output.setFocusTraversable(false);
        output.setPromptText("Тут з’являються введені команди та їхні результати. Довідка — команда help.");

        input.getStyleClass().add("command-input");
        input.setAccessibleText("Командний рядок");
        input.addEventFilter(KeyEvent.KEY_PRESSED, this::key);
        prompt.getStyleClass().add("command-prompt");
        prompt.setMinWidth(Label.USE_PREF_SIZE);
        prompt.setMaxWidth(420);  // довгий шлях не витісняє поле: видно його кінець
        prompt.setTextOverrun(OverrunStyle.LEADING_ELLIPSIS);
        line = new HBox(6, prompt, input);
        line.setAlignment(Pos.CENTER_LEFT);
        line.setPadding(new Insets(2, 4, 2, 4));
        line.getStyleClass().add("command-line");
        HBox.setHgrow(input, Priority.ALWAYS);
    }

    HBox commandLine() {
        return line;
    }

    TextArea output() {
        return output;
    }

    TextField input() {
        return input;
    }

    CommandHistory history() {
        return history;
    }

    void setOnEscape(Runnable onEscape) {
        this.onEscape = onEscape;
    }

    /** Каталог активної панелі: від нього рахуються відносні шляхи команд. */
    void setDirectory(String directory) {
        prompt.setText(ConsoleFormat.prompt(directory));
    }

    // ------------------------------------------------------------------ введення

    private void key(KeyEvent e) {
        KeyCode code = e.getCode();
        if (code == KeyCode.ENTER) {
            submit();
        } else if (code == KeyCode.UP && !e.isAltDown()) {
            show(history.previous(input.getText()));
        } else if (code == KeyCode.DOWN && !e.isAltDown()) {
            show(history.next(input.getText()));
        } else if (code == KeyCode.ESCAPE) {
            input.clear();
            onEscape.run();
        } else {
            return;
        }
        e.consume();
    }

    private void show(String text) {
        input.setText(text);
        input.end();
    }

    /** Виконує введене; порожній рядок нічого не робить. */
    void submit() {
        String text = input.getText();
        if (text.isBlank()) {
            return;
        }
        history.add(text);
        input.clear();
        onCommand.accept(text);
    }

    boolean isEmpty() {
        return input.getText().isEmpty();
    }

    /** Дописує текст у рядок і переводить у нього фокус: так набір у панелі потрапляє до командного рядка. */
    void type(String text) {
        input.requestFocus();
        input.end();
        input.insertText(input.getCaretPosition(), text);
    }

    void focus() {
        input.requestFocus();
        input.end();
    }

    /** Alt+F8: історія списком, найновіша — зверху; обрана команда потрапляє в рядок (без виконання). */
    void chooseFromHistory(Window owner) {
        List<String> commands = new java.util.ArrayList<>(history.commands());
        Collections.reverse(commands);
        Dialog<String> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Історія команд");
        dialog.setHeaderText(commands.isEmpty() ? "Команд ще не вводили" : "Оберіть команду, щоб вставити її в рядок");
        ListView<String> list = new ListView<>();
        list.getItems().setAll(commands);
        list.setPrefSize(560, 260);
        list.getSelectionModel().selectFirst();
        ButtonType insert = new ButtonType("Вставити", ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(insert, new ButtonType("Скасувати", ButtonData.CANCEL_CLOSE));
        dialog.getDialogPane().lookupButton(insert).disableProperty()
                .bind(list.getSelectionModel().selectedItemProperty().isNull());
        dialog.getDialogPane().setContent(list);
        list.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2 && list.getSelectionModel().getSelectedItem() != null) {
                dialog.setResult(list.getSelectionModel().getSelectedItem());
                dialog.close();
            }
        });
        dialog.setResultConverter(b -> b == insert ? list.getSelectionModel().getSelectedItem() : null);
        javafx.application.Platform.runLater(list::requestFocus);
        Optional<String> chosen = dialog.showAndWait();
        chosen.ifPresent(this::show);
        focus();
    }

    // ------------------------------------------------------------------ вивід

    /** Повторює команду із запрошенням, як у консолі: «D:\Projects> copy …». */
    void echo(String directory, String command) {
        print(ConsoleFormat.prompt(directory) + " " + command);
    }

    void print(String text) {
        if (!output.getText().isEmpty()) {
            output.appendText("\n");
        }
        output.appendText(text);
        trim();
        // курсор — на початок останнього рядка: видно кінець виводу, а не правий край найдовшого рядка
        output.positionCaret(output.getText().lastIndexOf('\n') + 1);
        output.setScrollLeft(0);
    }

    void error(String message) {
        print("Помилка: " + message);
    }

    void clear() {
        output.clear();
    }

    private void trim() {
        int length = output.getLength();
        if (length > MAX_OUTPUT) {
            String text = output.getText();
            int cut = text.indexOf('\n', length - MAX_OUTPUT);
            output.deleteText(0, cut < 0 ? length - MAX_OUTPUT : cut + 1);
        }
    }
}
