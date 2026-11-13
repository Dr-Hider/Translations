package com.example.translations.api.admin.service;

import com.example.translations.api.admin.dto.Replica;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.DatabaseSession;
import org.postgresql.PGConnection;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

@Service
public class ReplicaService {
    private static final String PUBLICATION = "chamber_pub";
    private static final String SOURCE_USER = "translations_replication";
    private static final String TABLE = "replication_management.replicas";
    private static final String SUBSCRIPTION_EXISTS = """
            SELECT EXISTS (SELECT FROM pg_catalog.pg_subscription
                WHERE subdbid = (SELECT oid FROM pg_catalog.pg_database WHERE datname = current_database())
                  AND subname = ?)
            """;
    private static final String TABLE_STATUS = """
            SELECT coalesce(bool_and(r.srsubstate = 'r'), false),
                   EXISTS (SELECT FROM pg_catalog.pg_stat_subscription p WHERE p.subid = s.oid
                           AND p.pid IS NOT NULL AND p.relid IS NULL)
            FROM pg_catalog.pg_subscription s
            LEFT JOIN pg_catalog.pg_subscription_rel r ON r.srsubid = s.oid
            WHERE s.subdbid = (SELECT oid FROM pg_catalog.pg_database WHERE datname = current_database())
              AND s.subname = ?
            GROUP BY s.oid
            """;

    private final DatabaseSession session;
    private final JdbcTemplate jdbc;

    public ReplicaService(DatabaseSession session, JdbcTemplate jdbc) {
        this.session = session;
        this.jdbc = jdbc;
    }

    public List<Replica> list() {
        requireAdmin();
        return jdbc.query("SELECT * FROM " + TABLE + " ORDER BY name",
                (row, index) -> new Replica(row.getString("name"), row.getString("host"), row.getInt("port"),
                        row.getString("database_name"), row.getString("username"), row.getString("subscription_name")));
    }

    public String sourceAddress() {
        String host = session.host();
        if (host.contains(":") && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        return host + ":" + session.port();
    }

    public Replica settings(String name, String address, String database, String username) {
        try {
            URI uri = URI.create("postgresql://" + address.strip());
            if (uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || !uri.getRawPath().isEmpty() || uri.getPort() > 65535
                    || uri.getPort() == 0) {
                throw new IllegalArgumentException();
            }
            if (name.isBlank() || database.isBlank() || username.isBlank()
                    || name.length() > 100 || database.length() > 63 || username.length() > 63) {
                throw new UserMessageException("Заполните название, имя базы и имя пользователя.");
            }
            String host = uri.getHost().replace("[", "").replace("]", "");
            return new Replica(name.strip(), host, uri.getPort() == -1 ? 5432 : uri.getPort(),
                    database.strip(), username.strip(), "translations_" + UUID.randomUUID().toString().replace("-", ""));
        } catch (UserMessageException exception) {
            throw exception;
        } catch (IllegalArgumentException exception) {
            throw new UserMessageException("Введите адрес сервера, например replica.example.com:5432.");
        }
    }

    public void create(Replica target, String sourceAddress, char[] sourcePassword, char[] targetPassword) {
        requireAdmin();
        if (!"logical".equals(jdbc.queryForObject("SHOW wal_level", String.class))) {
            throw new UserMessageException("Основной сервер ещё не готов к обмену данными. "
                    + "Включите логическую репликацию и перезапустите PostgreSQL.");
        }
        Replica source = settings("Источник", sourceAddress, session.database(), SOURCE_USER);
        requirePassword(sourcePassword);
        try (Connection remote = connect(target, targetPassword)) {
            String sourceIdentity = jdbc.queryForObject("SELECT system_identifier::text FROM pg_control_system()", String.class);
            Replica localSource = settings("Источник", sourceAddress(), session.database(), SOURCE_USER);
            verifySource(localSource, sourcePassword, sourceIdentity);
            if (sourceIdentity.equals(serverIdentity(remote))) {
                throw new UserMessageException("Для реплики нужен отдельный экземпляр PostgreSQL.");
            }
            jdbc.update("INSERT INTO " + TABLE + " (name, host, port, database_name, username, subscription_name) "
                    + "VALUES (?, ?, ?, ?, ?, ?)", target.name(), target.host(),
                    target.port(), target.database(), target.username(), target.subscription());
            try {
                prepareTarget(remote);
                try (var statement = remote.createStatement()) {
                    statement.execute("CREATE SUBSCRIPTION " + identifier(remote, target.subscription())
                            + " CONNECTION " + connectionLiteral(remote, source, sourcePassword)
                            + " PUBLICATION " + PUBLICATION + " WITH (copy_data = true, enabled = false)");
                    if (!hasSourceSlot(target.subscription())) {
                        statement.execute("DROP SUBSCRIPTION " + identifier(remote, target.subscription()));
                        throw new UserMessageException("Адрес основной базы ведёт к другому серверу. Проверьте адрес.");
                    }
                    statement.execute("ALTER SUBSCRIPTION " + identifier(remote, target.subscription()) + " ENABLE");
                }
            } catch (RuntimeException | SQLException exception) {
                if (subscriptionAbsent(remote, target, targetPassword)) {
                    jdbc.update("DELETE FROM " + TABLE + " WHERE subscription_name = ?", target.subscription());
                }
                throw exception;
            }
        } catch (SQLException exception) {
            throw failure("Не удалось подключить реплику. Проверьте доступность серверов, пароли и права для настройки.",
                    exception);
        }
    }

    private boolean hasSourceSlot(String name) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT FROM pg_catalog.pg_replication_slots
                    WHERE slot_name = ? AND database = current_database() AND plugin = 'pgoutput')
                """, Boolean.class, name));
    }

    public void update(Replica current, Replica changed, char[] password, String sourceAddress, char[] sourcePassword) {
        requireAdmin();
        try (Connection remote = connect(changed, password)) {
            if (!hasSubscription(remote, current.subscription())) {
                throw new UserMessageException("По новому адресу эта реплика не найдена. "
                        + "Для другого сервера используйте «Подключить реплику».");
            }
            if (!sourceAddress.isBlank() || sourcePassword.length != 0) {
                Replica source = settings("Источник", sourceAddress, session.database(), SOURCE_USER);
                verifySource(source, sourcePassword,
                        jdbc.queryForObject("SELECT system_identifier::text FROM pg_control_system()", String.class));
                try (var statement = remote.createStatement()) {
                    statement.execute("ALTER SUBSCRIPTION " + identifier(remote, current.subscription())
                            + " CONNECTION " + connectionLiteral(remote, source, sourcePassword));
                }
            }
            jdbc.update("UPDATE " + TABLE + " SET name = ?, host = ?, port = ?, database_name = ?, username = ? "
                    + "WHERE subscription_name = ?", changed.name(), changed.host(), changed.port(),
                    changed.database(), changed.username(), current.subscription());
        } catch (SQLException exception) {
            throw failure("Не удалось проверить новые параметры. Проверьте адрес, имя пользователя и пароль.", exception);
        }
    }

    public String status(Replica replica, char[] password) {
        requireAdmin();
        try (Connection remote = connect(replica, password);
             PreparedStatement statement = remote.prepareStatement(TABLE_STATUS)) {
            statement.setString(1, replica.subscription());
            try (var result = statement.executeQuery()) {
                if (!result.next()) {
                    return "Реплика на сервере не найдена.";
                }
                if (!result.getBoolean(2)) {
                    return "Связь с основным сервером пока не установлена.";
                }
                return result.getBoolean(1) ? "Реплика получает изменения."
                        : "Выполняется первоначальное копирование данных.";
            }
        } catch (SQLException exception) {
            throw failure("Не удалось проверить реплику. Проверьте адрес и данные для входа.", exception);
        }
    }

    public void delete(Replica replica, char[] password) {
        requireAdmin();
        try (Connection remote = connect(replica, password);
             var statement = remote.createStatement()) {
            statement.execute("DROP SUBSCRIPTION IF EXISTS "
                    + remote.unwrap(PGConnection.class).escapeIdentifier(replica.subscription()));
            jdbc.update("DELETE FROM " + TABLE + " WHERE subscription_name = ?", replica.subscription());
        } catch (SQLException exception) {
            throw failure("Не удалось отключить реплику. Проверьте доступ к обоим серверам и повторите попытку.", exception);
        }
    }

    private Connection connect(Replica target, char[] password) throws SQLException {
        requirePassword(password);
        var properties = new Properties();
        properties.setProperty("user", target.username());
        properties.setProperty("password", new String(password));
        properties.setProperty("connectTimeout", "8");
        properties.setProperty("socketTimeout", "45");
        properties.setProperty("requireAuth", "scram-sha-256");
        String database = URLEncoder.encode(target.database(), StandardCharsets.UTF_8);
        return DriverManager.getConnection("jdbc:postgresql://" + target.address() + "/" + database, properties);
    }

    private void verifySource(Replica source, char[] password, String identity) throws SQLException {
        try (Connection connection = connect(source, password)) {
            if (!identity.equals(serverIdentity(connection))) {
                throw new UserMessageException("Адрес основной базы должен вести к серверу, где работает бюро.");
            }
        }
    }

    private String serverIdentity(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT system_identifier::text FROM pg_control_system()")) {
            result.next();
            return result.getString(1);
        }
    }

    private void prepareTarget(Connection remote) throws SQLException {
        remote.setAutoCommit(false);
        try (var statement = remote.createStatement();
             var result = statement.executeQuery("""
                     SELECT EXISTS (SELECT FROM pg_catalog.pg_tables WHERE schemaname = 'public'),
                            to_regnamespace('translations_replica_setup') IS NOT NULL,
                            EXISTS (SELECT FROM pg_catalog.pg_subscription
                                WHERE subdbid = (SELECT oid FROM pg_catalog.pg_database
                                                 WHERE datname = current_database()))
                     """)) {
            result.next();
            if (result.getBoolean(3) || (result.getBoolean(1) && !result.getBoolean(2))) {
                throw new UserMessageException("Выберите пустую базу для реплики. В указанной базе уже есть таблицы.");
            }
            if (!result.getBoolean(1)) {
                statement.execute("SET LOCAL search_path TO public, pg_catalog");
                ScriptUtils.executeSqlScript(remote,
                        new EncodedResource(new ClassPathResource("database/tables.sql"), StandardCharsets.UTF_8));
                statement.execute("CREATE SCHEMA IF NOT EXISTS translations_replica_setup");
            } else {
                verifyEmptyTables(remote);
            }
            remote.commit();
        } catch (RuntimeException | SQLException exception) {
            remote.rollback();
            throw exception;
        } finally {
            remote.setAutoCommit(true);
        }
    }

    private void verifyEmptyTables(Connection remote) throws SQLException {
        try (var statement = remote.createStatement();
             var rows = statement.executeQuery("SELECT tablename FROM pg_catalog.pg_tables WHERE schemaname = 'public'");
             var check = remote.createStatement()) {
            while (rows.next()) {
                try (var result = check.executeQuery("SELECT EXISTS (SELECT FROM public."
                        + identifier(remote, rows.getString(1)) + ")")) {
                    result.next();
                    if (result.getBoolean(1)) {
                        throw new UserMessageException("В базе назначения уже есть данные. Выберите пустую базу.");
                    }
                }
            }
        }
    }

    private boolean subscriptionAbsent(Connection remote, Replica target, char[] password) {
        try {
            return !hasSubscription(remote, target.subscription());
        } catch (SQLException exception) {
            try (Connection retry = connect(target, password)) {
                return !hasSubscription(retry, target.subscription());
            } catch (SQLException unavailable) {
                return false;
            }
        }
    }

    private String connectionLiteral(Connection remote, Replica source, char[] password) throws SQLException {
        String connection = "host=" + parameter(source.host()) + " port=" + source.port()
                + " dbname=" + parameter(source.database()) + " user=" + parameter(SOURCE_USER)
                + " password=" + parameter(new String(password)) + " connect_timeout=8 sslmode=prefer";
        return "'" + remote.unwrap(PGConnection.class).escapeLiteral(connection) + "'";
    }

    private String identifier(Connection remote, String name) throws SQLException {
        return remote.unwrap(PGConnection.class).escapeIdentifier(name);
    }

    private boolean hasSubscription(Connection remote, String name) throws SQLException {
        try (var statement = remote.prepareStatement(SUBSCRIPTION_EXISTS)) {
            statement.setString(1, name);
            try (var result = statement.executeQuery()) {
                result.next();
                return result.getBoolean(1);
            }
        }
    }

    private static String parameter(String text) {
        return "'" + text.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    private void requirePassword(char[] password) {
        if (password.length == 0) {
            throw new UserMessageException("Введите пароль для подключения.");
        }
    }

    private void requireAdmin() {
        if (!session.isAdmin()) {
            throw new UserMessageException("Управлять репликами может администратор.");
        }
    }

    private UserMessageException failure(String message, SQLException exception) {
        // A PostgreSQL error from subscription setup can include the connection string.
        return new UserMessageException(message + ("28P01".equals(exception.getSQLState()) ? " Пароль не подошёл." : ""));
    }
}
