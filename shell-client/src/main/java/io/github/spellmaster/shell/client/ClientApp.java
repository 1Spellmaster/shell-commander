package io.github.spellmaster.shell.client;

import io.github.spellmaster.shell.common.AppInfo;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;

/**
 * Головний клас JavaFX-застосунку клієнта.
 */
public class ClientApp extends Application {

    private static final double WIDTH = 1000;
    private static final double HEIGHT = 650;

    @Override
    public void start(Stage stage) {
        BorderPane root = new BorderPane(new Label(AppInfo.NAME + " — клієнт файлового менеджера"));
        stage.setTitle(AppInfo.NAME);
        stage.setScene(new Scene(root, WIDTH, HEIGHT));
        stage.show();
    }
}
