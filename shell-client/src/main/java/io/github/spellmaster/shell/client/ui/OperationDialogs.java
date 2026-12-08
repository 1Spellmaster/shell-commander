package io.github.spellmaster.shell.client.ui;

import io.github.spellmaster.shell.client.operation.OperationTracker;
import io.github.spellmaster.shell.client.panel.Formats;
import io.github.spellmaster.shell.common.model.FileInfo;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.message.ConflictAction;
import io.github.spellmaster.shell.common.protocol.message.ConflictResponse;
import io.github.spellmaster.shell.common.protocol.message.Failure;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * Діалоги файлових операцій: місце призначення чи нове ім'я, підтвердження видалення, конфлікт імен,
 * помилка об'єкта й перелік необроблених об'єктів.
 *
 * <p>Діалоги запитань операції ({@link #conflict}, {@link #failure}) не блокують потік: поки вони відкриті,
 * клієнт і далі читає відповіді сервера (інакше сервер розірвав би з'єднання, що «зависло»). Відповідь
 * надсилається, коли діалог закривається, і лише одна: закриття вікна хрестиком — це «Скасувати».
 */
final class OperationDialogs {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    /** Стандартні кнопки JavaFX не мають українського напису. */
    private static final ButtonType CANCEL = new ButtonType("Скасувати", ButtonData.CANCEL_CLOSE);

    private OperationDialogs() {
    }

    // ------------------------------------------------------------------ перед операцією

    /**
     * Запитує текст: каталог призначення (F5, F6), нове ім'я (Shift+F6) чи ім'я каталогу (F7).
     *
     * @param selectBaseName виділити ім'я без розширення, щоб одразу ввести нове
     * @return введений текст як є (без обрізання пробілів) або порожньо, якщо дію скасовано
     */
    static Optional<String> askText(Window owner, String title, String header, String initial, String action,
                                    boolean selectBaseName) {
        Dialog<String> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        TextField field = new TextField(initial);
        field.setPrefColumnCount(40);
        dialog.getDialogPane().setContent(field);
        ButtonType ok = new ButtonType(action, ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().setAll(ok, CANCEL);
        Button okButton = (Button) dialog.getDialogPane().lookupButton(ok);
        okButton.disableProperty().bind(field.textProperty().isEmpty());
        dialog.setResultConverter(b -> b == ok ? field.getText() : null);
        Platform.runLater(() -> {
            field.requestFocus();
            int dot = initial.lastIndexOf('.');
            if (selectBaseName && dot > 0) {
                field.selectRange(0, dot);
            } else {
                field.selectAll();
            }
        });
        return dialog.showAndWait();
    }

    /** Підтвердження видалення (ФВ-09): що саме видаляється й що каталоги — разом із вмістом. */
    static boolean confirmDelete(Window owner, List<FileInfo> chosen) {
        long directories = chosen.stream().filter(FileInfo::directory).count();
        String what;
        if (chosen.size() == 1) {
            FileInfo f = chosen.getFirst();
            what = (f.directory() ? "каталог «" : "файл «") + f.name() + "»" + (f.directory() ? " разом із вмістом" : "");
        } else {
            what = Formats.objects(chosen.size())
                    + (directories > 0 ? " (з них каталогів: " + directories + ", разом із вмістом)" : "");
        }
        ButtonType delete = new ButtonType("Видалити", ButtonData.OK_DONE);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, "Видалені об’єкти не потрапляють до кошика.",
                delete, CANCEL);
        alert.initOwner(owner);
        alert.setTitle("Видалення");
        alert.setHeaderText("Видалити " + what + "?");
        return alert.showAndWait().filter(b -> b == delete).isPresent();
    }

    /** Підтвердження дії з українськими кнопками: {@code action} і «Скасувати». */
    static boolean confirm(Window owner, String title, String header, String text, String action) {
        ButtonType yes = new ButtonType(action, ButtonData.OK_DONE);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, text, yes, CANCEL);
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(header);
        return alert.showAndWait().filter(b -> b == yes).isPresent();
    }

    /** Повідомлення з українською кнопкою «Закрити» (стандартна кнопка JavaFX — англійське «OK», НФВ-04). */
    static Alert message(Alert.AlertType type, String message) {
        return new Alert(type, message, new ButtonType("Закрити", ButtonData.OK_DONE));
    }

    static void error(Window owner, String title, String message) {
        Alert alert = message(Alert.AlertType.ERROR, message);
        alert.initOwner(owner);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.show();
    }

    // ------------------------------------------------------------------ запитання операції

    /**
     * Конфлікт імен (ФВ-07, ФВ-08): замінити, пропустити, перейменувати або скасувати операцію;
     * для копіювання й переміщення — із застосуванням до всіх наступних конфліктів.
     */
    static Dialog<ButtonType> conflict(Window owner, OperationType type, ConflictResponse conflict,
                                       OperationTracker.Question question) {
        FileInfo source = conflict.source();
        FileInfo existing = conflict.existing();
        Dialog<ButtonType> dialog = question(owner, "Конфлікт імен");
        dialog.setHeaderText("У каталозі призначення вже є " + (existing.directory() ? "каталог" : "файл")
                + " «" + existing.name() + "»");

        GridPane grid = new GridPane(10, 4);
        grid.addRow(0, new Label(type == OperationType.RENAME ? "Перейменовується:" : "Новий:"), describe(source));
        grid.addRow(1, new Label("Наявний:"), describe(existing));
        Label hint = wrapping("«Перейменувати» — дати новому об’єкту вільне ім’я з номером, наприклад «"
                + numbered(source) + "».");
        CheckBox all = new CheckBox("Застосувати до всіх наступних конфліктів цієї операції");
        VBox content = new VBox(10, grid, hint);
        if (type != OperationType.RENAME) {  // перейменовується один об'єкт: «наступних» не буде
            content.getChildren().add(all);
        }
        content.setPrefWidth(520);
        dialog.getDialogPane().setContent(content);

        ButtonType replace = new ButtonType(ConflictAction.REPLACE.title(), ButtonData.YES);
        ButtonType skip = new ButtonType(ConflictAction.SKIP.title(), ButtonData.NO);
        // порядок кнопок задають їхні ролі: YES, NO, OK_DONE, CANCEL_CLOSE — зліва направо
        ButtonType rename = new ButtonType(ConflictAction.RENAME.title(), ButtonData.OK_DONE);
        ButtonType cancel = CANCEL;
        dialog.getDialogPane().getButtonTypes().setAll(replace, skip, rename, cancel);
        defaultButton(dialog, skip);  // Enter не має випадково замінити чужий файл
        dialog.setOnHidden(e -> {
            ButtonType b = dialog.getResult();
            if (b == replace || b == skip || b == rename) {
                ConflictAction action = b == replace ? ConflictAction.REPLACE
                        : b == skip ? ConflictAction.SKIP : ConflictAction.RENAME;
                question.decide(action, all.isSelected());
            } else {
                question.cancel();
            }
        });
        dialog.show();
        return dialog;
    }

    /** Помилка об'єкта під час копіювання чи переміщення (сценарій 2): продовжити, для всіх, скасувати. */
    static Dialog<ButtonType> failure(Window owner, Failure failure, OperationTracker.Question question) {
        Dialog<ButtonType> dialog = question(owner, "Помилка");
        dialog.setHeaderText("Не вдалося обробити об’єкт");
        VBox content = new VBox(8, wrapping(failure.path()), wrapping(failure.reason()),
                wrapping("Продовжити — пропустити цей об’єкт; для всіх — більше не зупинятися на помилках."));
        content.setPrefWidth(520);
        dialog.getDialogPane().setContent(content);

        ButtonType proceed = new ButtonType("Продовжити", ButtonData.YES);
        ButtonType proceedAll = new ButtonType("Продовжити для всіх", ButtonData.OK_DONE);
        ButtonType cancel = CANCEL;
        dialog.getDialogPane().getButtonTypes().setAll(proceed, proceedAll, cancel);
        defaultButton(dialog, proceed);
        dialog.setOnHidden(e -> {
            ButtonType b = dialog.getResult();
            if (b == proceed || b == proceedAll) {
                question.proceed(b == proceedAll);
            } else {
                question.cancel();
            }
        });
        dialog.show();
        return dialog;
    }

    private static Dialog<ButtonType> question(Window owner, String title) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.initModality(Modality.WINDOW_MODAL);  // блокує лише вікно своєї операції
        dialog.setTitle(title);
        return dialog;
    }

    private static void defaultButton(Dialog<ButtonType> dialog, ButtonType chosen) {
        for (ButtonType t : dialog.getDialogPane().getButtonTypes()) {
            ((Button) dialog.getDialogPane().lookupButton(t)).setDefaultButton(t == chosen);
        }
    }

    private static Label describe(FileInfo f) {
        String size = f.directory() ? "каталог" : Formats.human(f.size());
        Label label = wrapping(size + ", змінено " + Formats.date(f.modified(), ZONE) + "\n" + f.path());
        GridPane.setHgrow(label, Priority.ALWAYS);
        return label;
    }

    /**
     * Мітка, що переноситься на кілька рядків. У вмісті діалогу JavaFX така мітка без мінімальної висоти
     * стискається до одного рядка з «…»; мінімальна висота, що дорівнює потрібній, показує текст повністю.
     */
    private static Label wrapping(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMinHeight(Region.USE_PREF_SIZE);
        return label;
    }

    /** Приклад імені, яке сервер дасть під час «Перейменувати»: «звіт (2).txt» (номери — з 2). */
    static String numbered(FileInfo f) {
        String ext = f.extension();
        return f.baseName() + " (2)" + (ext.isEmpty() ? "" : "." + ext);
    }

    // ------------------------------------------------------------------ після операції

    /** Підсумок і перелік об'єктів, які не вдалося обробити (сценарій 3). */
    static void failures(Window owner, String title, String summary, List<Failure> failures) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle(title);
        dialog.setHeaderText(summary);
        TableView<Failure> table = new TableView<>();
        table.setRowFactory(t -> new TableRow<>() {
            @Override
            protected void updateItem(Failure f, boolean empty) {
                super.updateItem(f, empty);
                setTooltip(empty || f == null ? null : new Tooltip(f.path() + "\n" + f.reason()));  // довгі шляхи
            }
        });
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        TableColumn<Failure, String> path = new TableColumn<>("Об’єкт");
        path.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().path()));
        path.setPrefWidth(380);
        TableColumn<Failure, String> reason = new TableColumn<>("Причина");
        reason.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().reason()));
        reason.setPrefWidth(320);
        table.getColumns().setAll(List.of(path, reason));
        table.getItems().setAll(failures);
        table.setPrefSize(720, 300);
        Label caption = new Label("Не вдалося обробити: " + Formats.objects(failures.size()));
        VBox.setVgrow(table, Priority.ALWAYS);
        dialog.getDialogPane().setContent(new VBox(6, caption, table));
        dialog.getDialogPane().getButtonTypes().setAll(new ButtonType("Закрити", ButtonData.CANCEL_CLOSE));
        dialog.setResizable(true);
        dialog.show();
    }
}
