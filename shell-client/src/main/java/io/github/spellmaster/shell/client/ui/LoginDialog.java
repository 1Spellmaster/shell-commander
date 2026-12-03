package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.config.ClientConfig;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.common.AppInfo;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.Optional;

/**
 * Вікно входу (ФВ-01): адреса й порт сервера, логін і пароль. Підключення та перевірка пароля тривають
 * у фоновому потоці, тому вікно не завмирає; помилку показано у вікні, і можна спробувати знову.
 */
public final class LoginDialog {

    /** Дія входу; виконується у фоновому потоці. */
    public interface SignIn {
        /** @return логін користувача, що увійшов */
        String signIn(LoginInput input) throws ConnectionException;

        /** Користувач закрив вікно, поки вхід тривав: розпочате треба перервати. */
        void abort();
    }

    private final Stage stage = new Stage();
    private final SignIn action;
    private final TextField host = new TextField();
    private final TextField port = new TextField();
    private final TextField login = new TextField();
    private final PasswordField password = new PasswordField();
    private final Label error = new Label();
    private final ProgressIndicator busy = new ProgressIndicator();
    private final Button enter = new Button("Увійти");
    private final Button cancel = new Button("Скасувати");
    private boolean working;
    private String user;

    /**
     * @param owner    вікно, над яким показати вхід, або {@code null}
     * @param defaults адреса, порт і останній логін
     * @param notice   пояснення над полями (наприклад, чому з'єднання втрачено) або {@code null}
     */
    public LoginDialog(Window owner, ClientConfig defaults, String notice, SignIn action) {
        this.action = action;
        host.setText(defaults.host());
        port.setText(String.valueOf(defaults.port()));
        login.setText(defaults.login());
        host.setPromptText("наприклад, localhost або 192.168.1.10");
        port.setPrefColumnCount(5);

        GridPane form = new GridPane();
        form.setHgap(8);
        form.setVgap(8);
        ColumnConstraints labels = new ColumnConstraints();
        ColumnConstraints fields = new ColumnConstraints();
        fields.setHgrow(Priority.ALWAYS);
        form.getColumnConstraints().addAll(labels, fields);
        HBox server = new HBox(6, host, new Label("Порт:"), port);
        server.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(host, Priority.ALWAYS);
        form.addRow(0, new Label("Сервер:"), server);
        form.addRow(1, new Label("Логін:"), login);
        form.addRow(2, new Label("Пароль:"), password);

        error.setWrapText(true);
        error.setStyle("-fx-text-fill: #b00020;");
        error.setManaged(false);
        error.setVisible(false);

        busy.setPrefSize(18, 18);
        busy.setVisible(false);
        enter.setDefaultButton(true);
        cancel.setCancelButton(true);
        enter.setOnAction(e -> submit());
        cancel.setOnAction(e -> close());
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox buttons = new HBox(8, busy, gap, enter, cancel);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(12);
        root.setPadding(new Insets(16));
        if (notice != null && !notice.isBlank()) {
            Label note = new Label(notice);
            note.setWrapText(true);
            root.getChildren().add(note);
        }
        root.getChildren().addAll(form, error, buttons);
        root.setPrefWidth(420);

        stage.setTitle(AppInfo.NAME + " — вхід");
        stage.setResizable(false);
        stage.setScene(new Scene(root));
        if (owner != null) {
            stage.initOwner(owner);
            stage.initModality(Modality.WINDOW_MODAL);
        }
        stage.setOnCloseRequest(e -> {
            e.consume();
            close();
        });
        stage.setOnShown(e -> (login.getText().isBlank() ? login : password).requestFocus());
    }

    /** Показує вікно й чекає. @return логін користувача, що увійшов, або порожньо, якщо вхід скасовано */
    public Optional<String> showAndWait() {
        stage.showAndWait();
        return Optional.ofNullable(user);
    }

    private void submit() {
        LoginInput input;
        try {
            input = LoginInput.parse(host.getText(), port.getText(), login.getText(),
                    password.getText().toCharArray());
        } catch (IllegalArgumentException e) {
            showError(e.getMessage());
            return;
        }
        setWorking(true);
        Thread worker = new Thread(() -> {
            try {
                String signedIn = action.signIn(input);
                Platform.runLater(() -> succeeded(signedIn));
            } catch (ConnectionException e) {
                Platform.runLater(() -> failed(e));
            } catch (RuntimeException e) {
                Platform.runLater(() -> failed(new ConnectionException("Не вдалося увійти: " + e.getMessage())));
            }
        }, "shell-login");
        worker.setDaemon(true);
        worker.start();
    }

    private void succeeded(String signedIn) {
        if (!working) {
            return;  // вікно вже закрито
        }
        user = signedIn;
        working = false;
        stage.close();
    }

    private void failed(ConnectionException e) {
        if (!working) {
            return;
        }
        setWorking(false);
        showError(e.getMessage());
        password.clear();
        if (e.code() == ErrorCode.AUTH_FAILED) {
            password.requestFocus();
        } else {
            host.requestFocus();
        }
    }

    private void close() {
        if (working) {
            working = false;
            action.abort();
        }
        stage.close();
    }

    private void setWorking(boolean value) {
        working = value;
        busy.setVisible(value);
        enter.setDisable(value);
        host.setDisable(value);
        port.setDisable(value);
        login.setDisable(value);
        password.setDisable(value);
        if (value) {
            error.setVisible(false);
            error.setManaged(false);
        }
    }

    private void showError(String text) {
        error.setText(text);
        error.setManaged(true);
        error.setVisible(true);
        stage.sizeToScene();
    }
}
