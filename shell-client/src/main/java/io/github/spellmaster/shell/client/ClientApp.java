package io.github.spellmaster.shell.client;

import io.github.spellmaster.shell.client.config.ClientConfig;
import io.github.spellmaster.shell.client.connection.Connection;
import io.github.spellmaster.shell.client.connection.ConnectionException;
import io.github.spellmaster.shell.client.connection.ConnectionListener;
import io.github.spellmaster.shell.client.connection.ConnectionStatus;
import io.github.spellmaster.shell.client.ui.LoginDialog;
import io.github.spellmaster.shell.client.ui.LoginInput;
import io.github.spellmaster.shell.client.ui.MainWindow;
import io.github.spellmaster.shell.common.AppPaths;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.stage.Stage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Головний клас JavaFX-застосунку клієнта: під час запуску запитує адресу сервера, логін і пароль (ФВ-01),
 * а якщо з'єднання розірвано, повідомляє про це й пропонує підключитися знову (НФВ-02).
 *
 * <p>Ключ запуску {@code --config <файл>} задає інший файл налаштувань замість client.properties
 * у робочому каталозі.
 */
public class ClientApp extends Application {

    private static final Logger LOG = Logger.getLogger(ClientApp.class.getName());

    private final Connection connection = new Connection(Platform::runLater);
    private Path configFile;
    private ClientConfig config;
    private String configProblem;
    private MainWindow main;
    private boolean signingIn;
    private volatile boolean aborted;

    @Override
    public void init() {
        List<String> args = getParameters().getRaw();
        int at = args.indexOf("--config");
        configFile = at >= 0 && at + 1 < args.size() ? Path.of(args.get(at + 1))
                : AppPaths.defaultFile(ClientConfig.DEFAULT_FILE);  // встановлена програма — у %APPDATA%\Shell
        try {
            config = ClientConfig.load(configFile);
        } catch (IOException | IllegalArgumentException e) {
            config = ClientConfig.defaults();
            configProblem = "Налаштування з файлу " + configFile + " не прочитано (" + e.getMessage()
                    + "), використано типові";
        }
    }

    @Override
    public void start(Stage stage) {
        main = new MainWindow(stage, connection, new MainWindow.Actions() {
            @Override
            public void connect() {
                openLogin(null);
            }

            @Override
            public void disconnect() {
                connection.disconnect();
            }

            @Override
            public void exit() {
                Platform.exit();
            }
        });
        connection.addListener(new ConnectionListener() {
            @Override
            public void statusChanged(ConnectionStatus status) {
                main.showStatus(status, connection.user(), connection.server());
            }

            @Override
            public void connectionLost(String reason) {
                offerReconnect(reason);
            }
        });
        if (openLogin(configProblem)) {
            stage.show();
        } else {
            Platform.exit();  // під час запуску вхід скасовано
        }
    }

    @Override
    public void stop() {
        connection.close();
    }

    /** @return {@code true}, якщо користувач увійшов */
    private boolean openLogin(String notice) {
        signingIn = true;
        try {
            Stage owner = main.stage().isShowing() ? main.stage() : null;
            return new LoginDialog(owner, config, notice, new LoginDialog.SignIn() {
                @Override
                public String signIn(LoginInput input) throws ConnectionException {
                    return ClientApp.this.signIn(input);
                }

                @Override
                public void abort() {
                    aborted = true;
                    connection.disconnect();
                }
            }).showAndWait().isPresent();
        } finally {
            signingIn = false;
        }
    }

    /** Підключається (якщо треба) і входить; виконується у фоновому потоці вікна входу. */
    private String signIn(LoginInput input) throws ConnectionException {
        aborted = false;
        boolean otherServer = !input.address().equals(connection.server());
        if (connection.status() == ConnectionStatus.AUTHENTICATED || (otherServer
                && connection.status() == ConnectionStatus.CONNECTED)) {
            connection.disconnect();
        }
        if (connection.status() == ConnectionStatus.DISCONNECTED) {
            connection.connect(input.host(), input.port());
        }
        if (aborted) {
            connection.disconnect();
            throw new ConnectionException("Вхід скасовано");
        }
        String user = connection.login(input.login(), input.password());
        config = config.with(input.host(), input.port(), user);
        try {
            config.save(configFile);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Не вдалося зберегти налаштування в " + configFile, e);
        }
        return user;
    }

    /** НФВ-02: про розрив повідомляється, і користувач може підключитися знову. */
    private void offerReconnect(String reason) {
        if (signingIn) {
            return;  // вікно входу саме покаже, що сталося
        }
        ButtonType again = new ButtonType("Підключитися знову", ButtonBar.ButtonData.OK_DONE);
        ButtonType later = new ButtonType("Закрити", ButtonBar.ButtonData.CANCEL_CLOSE);
        Alert alert = new Alert(Alert.AlertType.WARNING, reason + ".", again, later);
        alert.initOwner(main.stage());
        alert.setTitle("З'єднання втрачено");
        alert.setHeaderText("З'єднання із сервером втрачено");
        if (alert.showAndWait().filter(again::equals).isPresent()) {
            openLogin(reason + ". Увійдіть знову.");
        }
    }
}
