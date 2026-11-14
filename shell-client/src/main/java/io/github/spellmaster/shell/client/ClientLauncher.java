package io.github.spellmaster.shell.client;

import javafx.application.Application;

/**
 * Точка входу клієнта.
 * <p>
 * Клас не успадковує {@link Application}: так JavaFX-застосунок можна запускати
 * з class path, зокрема з jar-архіву разом із залежностями.
 */
public final class ClientLauncher {

    private ClientLauncher() {
    }

    public static void main(String[] args) {
        Application.launch(ClientApp.class, args);
    }
}
