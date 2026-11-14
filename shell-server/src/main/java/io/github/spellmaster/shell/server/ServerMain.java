package io.github.spellmaster.shell.server;

import io.github.spellmaster.shell.common.AppInfo;

/**
 * Точка входу серверного застосунку.
 */
public final class ServerMain {

    private ServerMain() {
    }

    public static void main(String[] args) {
        System.out.println(AppInfo.NAME + " server: каркас застосунку");
    }
}
