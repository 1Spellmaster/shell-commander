package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.connection.ConnectionStatus;
import io.github.spellmaster.shell.common.AppInfo;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;

/**
 * Головне вікно клієнта. Поки що показує стан з'єднання й дає підключитися чи відключитися;
 * файлові панелі, командний рядок і клавіші операцій займуть його центр.
 */
public final class MainWindow {

    private static final double WIDTH = 1000;
    private static final double HEIGHT = 650;

    /** Дії меню. */
    public interface Actions {
        void connect();

        void disconnect();

        void exit();
    }

    private final Stage stage;
    private final Label welcome = new Label();
    private final Label status = new Label();
    private final MenuItem connect = new MenuItem("Підключитися…");
    private final MenuItem disconnect = new MenuItem("Відключитися");

    public MainWindow(Stage stage, Actions actions) {
        this.stage = stage;
        connect.setOnAction(e -> actions.connect());
        disconnect.setOnAction(e -> actions.disconnect());
        MenuItem exit = new MenuItem("Вийти");
        exit.setOnAction(e -> actions.exit());
        MenuBar menu = new MenuBar(new Menu("Файл", null, connect, disconnect, new SeparatorMenuItem(), exit));

        HBox statusBar = new HBox(status);
        statusBar.setPadding(new Insets(3, 8, 3, 8));
        statusBar.setStyle("-fx-border-color: -fx-box-border; -fx-border-width: 1 0 0 0;");

        BorderPane root = new BorderPane(welcome);
        root.setTop(menu);
        root.setBottom(statusBar);
        stage.setScene(new Scene(root, WIDTH, HEIGHT));
        showStatus(ConnectionStatus.DISCONNECTED, null, null);
    }

    public Stage stage() {
        return stage;
    }

    /** Показує стан з'єднання в заголовку, рядку стану й меню. */
    public void showStatus(ConnectionStatus state, String user, String server) {
        boolean in = state == ConnectionStatus.AUTHENTICATED;
        connect.setDisable(state != ConnectionStatus.DISCONNECTED);
        disconnect.setDisable(state == ConnectionStatus.DISCONNECTED);
        stage.setTitle(in ? AppInfo.NAME + " — " + user + "@" + server : AppInfo.NAME);
        status.setText(state.title() + (server != null ? ": " + server : "") + (in ? ", користувач " + user : ""));
        welcome.setText(in ? "Ви увійшли як «" + user + "» на сервер " + server
                : "Немає з'єднання із сервером. Підключитися: Файл → Підключитися…");
    }
}
