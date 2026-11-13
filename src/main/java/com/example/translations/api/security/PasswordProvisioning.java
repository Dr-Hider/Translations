package com.example.translations.api.security;

import org.postgresql.PGConnection;

import java.io.Console;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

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
        Map<UserProfile, char[]> passwords = new EnumMap<>(UserProfile.class);
        char[] ownerPassword = console.readPassword("Пароль роли %s: ", owner);
        if (ownerPassword == null) {
            return;
        }

        try {
            for (UserProfile profile : UserProfile.values()) {
                char[] password = readPassword(console, profile.username());
                if (passwords.values().stream().anyMatch(existing -> Arrays.equals(existing, password))) {
                    erase(password);
                    throw new IllegalArgumentException("Учётным записям нужны разные пароли.");
                }
                passwords.put(profile, password);
            }

            try (var connection = session.getConnection(owner, new String(ownerPassword))) {
                connection.setAutoCommit(false);
                PGConnection postgres = connection.unwrap(PGConnection.class);
                for (var entry : passwords.entrySet()) {
                    postgres.alterUserPassword(entry.getKey().username(), entry.getValue(), "scram-sha-256");
                }
                connection.commit();
            }
            console.printf("Пароли всех трёх профилей установлены.%n");
        } finally {
            erase(ownerPassword);
            passwords.values().forEach(PasswordProvisioning::erase);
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
