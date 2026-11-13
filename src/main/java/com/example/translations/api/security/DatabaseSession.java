package com.example.translations.api.security;

import com.example.translations.api.exception.UserMessageException;

import org.postgresql.PGConnection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Properties;

@Component
public class DatabaseSession extends AbstractDataSource {
    public static final String ADMIN = "translations_admin";
    public static final String READER = "translations_reader";

    private final String host;
    private final int port;
    private final String database;
    private String username;
    private char[] password;

    public DatabaseSession(
            @Value("${translations.database.host}") String host,
            @Value("${translations.database.port}") int port,
            @Value("${translations.database.name}") String database
    ) {
        this.host = host;
        this.port = port;
        this.database = database;
    }

    public synchronized void login(String username, char[] password) throws SQLException {
        if (!ADMIN.equals(username) && !READER.equals(username)) {
            throw new UserMessageException("Выберите профиль для входа.");
        }

        try (Connection connection = connect(database, username, new String(password));
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT current_user, has_table_privilege(current_user, "
                     + "'public.translation_orders', 'INSERT') AS can_write")) {
            if (!result.next() || !username.equals(result.getString(1))
                    || ADMIN.equals(username) != result.getBoolean("can_write")) {
                throw new UserMessageException("Этот профиль недоступен. Обратитесь к администратору.");
            }
        }

        logout();
        this.username = username;
        this.password = password.clone();
    }

    public synchronized void logout() {
        if (password != null) {
            Arrays.fill(password, '\0');
        }
        username = null;
        password = null;
    }

    public synchronized void changePassword(char[] newPassword) throws SQLException {
        PasswordPolicy.validate(newPassword);
        try (Connection connection = getConnection()) {
            connection.unwrap(PGConnection.class).alterUserPassword(username, newPassword.clone(), "scram-sha-256");
        }

        Arrays.fill(password, '\0');
        password = newPassword.clone();
    }

    public boolean isAdmin() {
        return ADMIN.equals(username());
    }

    public synchronized String username() {
        return username;
    }

    public synchronized String passwordForBackup() {
        if (!isAdmin()) {
            throw new IllegalStateException("Резервное копирование доступно администратору.");
        }
        return new String(password);
    }

    @Override
    public synchronized Connection getConnection() throws SQLException {
        if (username == null) {
            throw new SQLException("Войдите в приложение.");
        }
        return connect(database, username, new String(password));
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return connect(database, username, password);
    }

    public Connection connect(String database, String username, String password) throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", username);
        properties.setProperty("password", password);
        properties.setProperty("ApplicationName", "Translations Desktop");
        properties.setProperty("connectTimeout", "5");
        properties.setProperty("requireAuth", "scram-sha-256");
        return DriverManager.getConnection("jdbc:postgresql://" + host + ":" + port + "/" + database, properties);
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    public String database() {
        return database;
    }
}
