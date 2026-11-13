package com.example.translations.api.security;

import org.postgresql.PGConnection;

import java.io.Console;
import java.sql.SQLException;
import java.util.Arrays;

public final class PasswordProvisioning {
    private PasswordProvisioning() {
    }

    public static void run(DatabaseSession session) throws SQLException {
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException("Запустите установку паролей в интерактивной консоли.");
        }

        String owner = console.readLine("Роль PostgreSQL для установки [postgres]: ").strip();
        if (owner.isEmpty()) {
            owner = "postgres";
        }
        char[] admin = null;
        char[] reader = null;
        char[] ownerPassword = console.readPassword("Пароль роли %s: ", owner);
        if (ownerPassword == null) {
            return;
        }

        try {
            admin = readPassword(console, DatabaseSession.ADMIN);
            reader = readPassword(console, DatabaseSession.READER);
            if (Arrays.equals(admin, reader)) {
                throw new IllegalArgumentException("Учётным записям нужны разные пароли.");
            }

            try (var connection = session.getConnection(owner, new String(ownerPassword))) {
                connection.setAutoCommit(false);
                PGConnection postgres = connection.unwrap(PGConnection.class);
                postgres.alterUserPassword(DatabaseSession.ADMIN, admin, "scram-sha-256");
                postgres.alterUserPassword(DatabaseSession.READER, reader, "scram-sha-256");
                connection.commit();
            }
            console.printf("Пароли обеих ролей установлены.%n");
        } finally {
            erase(ownerPassword);
            erase(admin);
            erase(reader);
        }
    }

    private static char[] readPassword(Console console, String username) {
        char[] password = console.readPassword("Новый пароль %s: ", username);
        if (password == null) {
            throw new IllegalArgumentException("Ввод прерван.");
        }
        try {
            PasswordPolicy.validate(password);
            return password;
        } catch (RuntimeException exception) {
            erase(password);
            throw exception;
        }
    }

    private static void erase(char[] password) {
        if (password != null) {
            Arrays.fill(password, '\0');
        }
    }
}
