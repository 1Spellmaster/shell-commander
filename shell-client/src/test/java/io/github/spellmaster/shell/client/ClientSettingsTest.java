package io.github.spellmaster.shell.client;

import io.github.spellmaster.shell.client.config.ClientConfig;
import io.github.spellmaster.shell.client.connection.Responses;
import io.github.spellmaster.shell.client.ui.LoginInput;
import io.github.spellmaster.shell.common.model.OperationState;
import io.github.spellmaster.shell.common.model.OperationType;
import io.github.spellmaster.shell.common.protocol.Protocol;
import io.github.spellmaster.shell.common.protocol.message.DirectoryResponse;
import io.github.spellmaster.shell.common.protocol.message.ErrorCode;
import io.github.spellmaster.shell.common.protocol.message.ErrorResponse;
import io.github.spellmaster.shell.common.protocol.message.FailuresResponse;
import io.github.spellmaster.shell.common.protocol.message.OperationResponse;
import io.github.spellmaster.shell.common.protocol.message.ProgressResponse;
import io.github.spellmaster.shell.common.protocol.message.SearchResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Налаштування client.properties, перевірка вікна входу й правила завершення запиту. */
class ClientSettingsTest {

    @TempDir
    Path dir;

    @Test
    void missingFileMeansLocalServer() throws IOException {
        ClientConfig config = ClientConfig.load(dir.resolve("client.properties"));
        assertEquals(new ClientConfig("localhost", Protocol.DEFAULT_PORT, ""), config);
    }

    @Test
    void settingsAreSavedWithoutPassword() throws IOException {
        Path file = dir.resolve("client.properties");
        new ClientConfig("192.168.1.10", 7100, "Марія").save(file);

        assertEquals(new ClientConfig("192.168.1.10", 7100, "Марія"), ClientConfig.load(file));
        assertFalse(Files.readString(file).toLowerCase().contains("password"));
        String text = Files.readString(file);
        assertTrue(text.startsWith("# Налаштування клієнта Shell"), "коментар читається в «Блокноті»: " + text);
        assertTrue(text.contains("login=Марія"), "кирилиця без \\uXXXX: " + text);
    }

    @Test
    void invalidPortIsReported() throws IOException {
        Path file = dir.resolve("client.properties");
        Files.writeString(file, "port=сім\n");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ClientConfig.load(file));
        assertTrue(e.getMessage().contains("Некоректний порт"), e.getMessage());
        Files.writeString(file, "port=70000\n");
        assertThrows(IllegalArgumentException.class, () -> ClientConfig.load(file));
    }

    @Test
    void loginFormIsChecked() {
        LoginInput ok = LoginInput.parse(" localhost ", " 7007 ", " admin ", "secret".toCharArray());
        assertEquals("localhost:7007", ok.address());
        assertEquals("admin", ok.login());

        assertEquals("Вкажіть адресу сервера", error(" ", "7007", "admin", "secret"));
        assertEquals("Порт має бути числом від 1 до 65535", error("localhost", "сім", "admin", "secret"));
        assertEquals("Порт має бути числом від 1 до 65535", error("localhost", "0", "admin", "secret"));
        assertEquals("Вкажіть логін", error("localhost", "7007", "", "secret"));
        assertEquals("Вкажіть пароль", error("localhost", "7007", "admin", ""));
    }

    @Test
    void requestEndsOnlyWithFinalMessage() {
        assertFalse(Responses.isFinal(new ProgressResponse(1, null, 0, -1, 0, -1)));
        assertFalse(Responses.isFinal(new SearchResponse(1, List.of())));
        assertFalse(Responses.isFinal(new FailuresResponse(1, List.of())));
        assertFalse(Responses.isFinal(new DirectoryResponse(1, "C:\\", null, List.of(), true)));
        assertTrue(Responses.isFinal(new DirectoryResponse(1, "C:\\", null, List.of(), false)));
        assertTrue(Responses.isFinal(new OperationResponse(1, OperationType.COPY, OperationState.COMPLETED, 0,
                List.of(), null)));
        assertTrue(Responses.isFinal(new ErrorResponse(1, ErrorCode.NOT_FOUND, null)));
    }

    private static String error(String host, String port, String login, String password) {
        return assertThrows(IllegalArgumentException.class,
                () -> LoginInput.parse(host, port, login, password.toCharArray())).getMessage();
    }
}
