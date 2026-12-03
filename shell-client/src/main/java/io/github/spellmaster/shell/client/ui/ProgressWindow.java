package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import javafx.animation.PauseTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.Duration;

/**
 * Вікно ходу файлової операції (ФВ-16): поточний об'єкт, смуга прогресу, оброблені обсяги й кнопка
 * «Скасувати». Вікно не модальне — з панелями можна працювати далі. Швидкі операції завершуються,
 * перш ніж вікно встигне з'явитися, тож воно показується лише через {@link #DELAY}.
 */
final class ProgressWindow {

    static final Duration DELAY = Duration.millis(400);
    private static final double WIDTH = 460;

    private final Stage stage = new Stage();
    private final Label current = new Label(" ");
    private final ProgressBar bar = new ProgressBar(ProgressBar.INDETERMINATE_PROGRESS);
    private final Label counts = new Label("Підрахунок обсягу…");
    private final Button cancel = new Button("Скасувати");
    private final PauseTransition delay = new PauseTransition(DELAY);
    private boolean closed;

    /**
     * @param title       назва операції («Копіювання»)
     * @param description що й куди («Копіювання: 3 об'єкти до «D:\Backup»»)
     * @param onCancel    користувач натиснув «Скасувати» або закрив вікно
     */
    ProgressWindow(Window owner, String title, String description, Runnable onCancel) {
        stage.initOwner(owner);
        stage.initModality(Modality.NONE);
        stage.setTitle(title);
        stage.setResizable(false);

        Label what = new Label(description);
        what.setWrapText(true);
        what.setMaxWidth(WIDTH);
        current.setTextOverrun(OverrunStyle.CENTER_ELLIPSIS);  // шлях видно з обох кінців
        current.setMaxWidth(WIDTH);
        bar.setPrefWidth(WIDTH);
        cancel.setCancelButton(true);
        cancel.setOnAction(e -> onCancel.run());
        HBox buttons = new HBox(cancel);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        VBox root = new VBox(8, what, current, bar, counts, buttons);
        root.setPadding(new Insets(12));
        stage.setScene(new Scene(root));
        stage.setOnCloseRequest(e -> {
            e.consume();  // вікно закривається, лише коли операція завершилася
            onCancel.run();
        });
        delay.setOnFinished(e -> show());
        delay.play();
    }

    /** Новий стан ходу виконання. Під час пошуку чи підрахунку обсягу загальні значення невідомі (-1). */
    void update(ProgressResponse p) {
        if (p.currentPath() != null) {
            current.setText(p.currentPath());
        }
        int percent = p.percent();
        bar.setProgress(percent < 0 ? ProgressBar.INDETERMINATE_PROGRESS : percent / 100.0);
        StringBuilder text = new StringBuilder("Об’єктів: ").append(p.processedItems());
        if (p.totalItems() >= 0) {
            text.append(" з ").append(p.totalItems());
        } else {
            text.append(" (обсяг ще підраховується)");
        }
        if (p.totalBytes() > 0) {
            text.append(" · ").append(Formats.human(p.processedBytes()))
                    .append(" з ").append(Formats.human(p.totalBytes()));
        }
        if (percent >= 0) {
            text.append(" · ").append(percent).append('%');
        }
        counts.setText(text.toString());
    }

    /** Скасування надіслано: друге натискання нічого не змінило б. */
    void cancelling() {
        cancel.setDisable(true);
        cancel.setText("Скасування…");
    }

    /** Вікно, якому належать запитання операції; воно з'являється негайно, якщо ще не показане. */
    Window window() {
        show();
        return stage;
    }

    void close() {
        closed = true;
        delay.stop();
        stage.close();
    }

    boolean isShowing() {
        return stage.isShowing();
    }

    Stage stage() {
        return stage;
    }

    private void show() {
        delay.stop();
        if (!closed && !stage.isShowing()) {
            stage.show();
        }
    }
}
