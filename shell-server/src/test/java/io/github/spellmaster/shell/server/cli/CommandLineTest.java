package io.github.spellmaster.shell.server.cli;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CommandLineTest {

    @Test
    void noArgumentsMeansRunWithDefaultConfig() {
        CommandLine cl = CommandLine.parse();
        assertEquals(CommandLine.Action.RUN, cl.action());
        assertEquals(Path.of("server.properties"), cl.config());
        assertNull(cl.login());
    }

    @Test
    void parsesAccountActionsAndConfig() {
        CommandLine add = CommandLine.parse("--config", "conf\\my.properties", "--add-user", "admin");
        assertEquals(CommandLine.Action.ADD_USER, add.action());
        assertEquals("admin", add.login());
        assertEquals(Path.of("conf\\my.properties"), add.config());

        assertEquals(CommandLine.Action.CHANGE_PASSWORD, CommandLine.parse("--passwd", "admin").action());
        assertEquals(CommandLine.Action.DELETE_USER, CommandLine.parse("--delete-user", "guest").action());
        assertEquals(CommandLine.Action.LIST_USERS, CommandLine.parse("--list-users").action());
        assertEquals(CommandLine.Action.HELP, CommandLine.parse("--help").action());
    }

    @Test
    void rejectsBadArguments() {
        assertThrows(IllegalArgumentException.class, () -> CommandLine.parse("--format", "C:"));
        assertThrows(IllegalArgumentException.class, () -> CommandLine.parse("--add-user"));
        assertThrows(IllegalArgumentException.class, () -> CommandLine.parse("--add-user", "--list-users"));
        assertThrows(IllegalArgumentException.class, () -> CommandLine.parse("--list-users", "--help"));
        assertThrows(IllegalArgumentException.class, () -> CommandLine.parse("--config"));
    }
}
