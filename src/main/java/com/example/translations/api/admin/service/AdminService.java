package com.example.translations.api.admin.service;

import com.example.translations.api.admin.dto.RestoreMode;
import com.example.translations.api.admin.repository.AdminRepository;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.DatabaseSession;
import org.postgresql.PGConnection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class AdminService {
    private final DatabaseSession session;
    private final AdminRepository repository;
    private final Path postgresBin;

    public AdminService(
            DatabaseSession session,
            AdminRepository repository,
            @Value("${translations.admin.postgres-bin}") String postgresBin
    ) {
        this.session = session;
        this.repository = repository;
        this.postgresBin = Path.of(postgresBin);
    }

    public void backup(Path path) throws IOException, InterruptedException {
        requireAdmin();

        Path destination = path.toAbsolutePath();
        if (Files.exists(destination)) {
            throw new UserMessageException("Файл с таким именем уже существует. Выберите другое имя.");
        }

        Path temporary = Files.createTempFile(destination.getParent(), "translations_", ".partial");
        try {
            List<String> arguments = postgresCommand("pg_dump", session.username(), session.database());
            arguments.addAll(List.of("--format=custom", "--no-publications", "--no-subscriptions",
                    "--exclude-table-data=replication_management.replicas", "--file", temporary.toString()));
            run(arguments, postgresEnvironment(session.passwordForBackup()));
            Files.move(temporary, destination);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public String restore(Path path, String username, char[] password) throws IOException, InterruptedException {
        return restore(path, username, password, RestoreMode.TEST_DATABASE);
    }

    public String restore(Path path, String username, char[] password, RestoreMode mode)
            throws IOException, InterruptedException {
        requireAdmin();
        if (!Files.isRegularFile(path)) {
            throw new UserMessageException("Выберите существующий файл резервной копии.");
        }
        if (username.isBlank()) {
            throw new UserMessageException("Введите имя учётной записи для восстановления.");
        }
        if (mode == RestoreMode.REPLACE_CURRENT) {
            checkReplaceAllowed(username, new String(password));
        }
        String database = "translations_restore_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        Map<String, String> environment = postgresEnvironment(new String(password));
        try {
            run(List.of(postgresBin.resolve("pg_restore").toString(), "--list", path.toAbsolutePath().toString()),
                    environment);
        } catch (IOException exception) {
            throw new UserMessageException("Не удалось прочитать резервную копию. Проверьте файл или выберите другую копию.",
                    exception);
        }
        try {
            run(List.of(postgresBin.resolve("createdb").toString(), "-h", session.host(), "-p",
                    String.valueOf(session.port()), "-U", username, "-w", "--template=template0", database), environment);
        } catch (IOException exception) {
            throw new UserMessageException("Не удалось подготовить место для восстановления. Проверьте имя и пароль "
                    + "учётной записи. Если проблема повторится, обратитесь к администратору.", exception);
        }
        String previous;
        try {
            List<String> arguments = postgresCommand("pg_restore", username, database);
            arguments.addAll(List.of("--single-transaction", "--exit-on-error", "--no-owner",
                    "--no-publications", "--no-subscriptions", path.toAbsolutePath().toString()));
            run(arguments, environment);
            if (mode == RestoreMode.TEST_DATABASE) {
                return database;
            }
            prepareReplacement(database, username, new String(password));
            previous = "translations_previous_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        } catch (IOException | InterruptedException | RuntimeException exception) {
            try {
                run(List.of(postgresBin.resolve("dropdb").toString(), "-h", session.host(), "-p",
                        String.valueOf(session.port()), "-U", username, "-w", database), environment);
            } catch (IOException | InterruptedException cleanup) {
                exception.addSuppressed(cleanup);
                throw new IOException("Сбой восстановления и удаления тестовой базы " + database + ".\n"
                        + exception.getMessage() + "\n" + cleanup.getMessage(), exception);
            }
            throw exception;
        }

        // Keep the restored database on a failed or unconfirmed switch.
        replaceCurrent(database, previous, username, new String(password));
        return previous;
    }

    private void checkReplaceAllowed(String username, String password) {
        if (Set.of("postgres", "template0", "template1").contains(session.database())) {
            throw new UserMessageException("Служебную базу нельзя заменить через приложение.");
        }
        try (Connection connection = session.connect("postgres", username, password)) {
            checkReplication(connection);
            try (var statement = connection.prepareStatement("""
                    SELECT EXISTS (SELECT FROM pg_catalog.pg_stat_activity
                                   WHERE datname = ? AND backend_type = 'client backend')
                    """)) {
                statement.setString(1, session.database());
                try (var rows = statement.executeQuery()) {
                    if (rows.next() && rows.getBoolean(1)) {
                        throw new UserMessageException("Рабочая база сейчас используется. "
                                + "Закройте другие подключения и повторите замену.");
                    }
                }
            }
        } catch (SQLException exception) {
            throw new UserMessageException("Не удалось проверить рабочую базу. Проверьте данные для входа.", exception);
        }
    }

    private void checkReplication(Connection connection) throws SQLException {
        try (var statement = connection.prepareStatement("""
                SELECT EXISTS (SELECT FROM pg_catalog.pg_replication_slots WHERE database = ?)
                    OR EXISTS (SELECT FROM pg_catalog.pg_subscription WHERE subdbid =
                        (SELECT oid FROM pg_catalog.pg_database WHERE datname = ?))
                """)) {
            statement.setString(1, session.database());
            statement.setString(2, session.database());
            try (var rows = statement.executeQuery()) {
                if (rows.next() && rows.getBoolean(1)) {
                    throw new UserMessageException("Сначала отключите обмен данными для рабочей базы, затем повторите замену.");
                }
            }
        }
    }

    private void prepareReplacement(String database, String username, String password) {
        try (Connection connection = session.connect(database, session.username(), session.passwordForBackup());
             var statement = connection.createStatement()) {
            for (Relation relation : Relation.values()) {
                statement.executeQuery("SELECT * FROM " + relation.qualifiedName() + " LIMIT 0").close();
            }
            statement.executeQuery("SELECT * FROM replication_management.replicas LIMIT 0").close();
        } catch (SQLException exception) {
            throw new UserMessageException("В копии не хватает данных или настроек для работы приложения. "
                    + "Выберите другую копию или откройте её как тестовую базу.", exception);
        }

        String tables = Arrays.stream(Relation.values()).filter(Relation::editable)
                .map(Relation::qualifiedName).collect(Collectors.joining(", "));
        try (Connection connection = session.connect(database, username, password);
             var statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM replication_management.replicas");
            statement.execute("CREATE PUBLICATION chamber_pub FOR TABLE " + tables);
        } catch (SQLException exception) {
            throw new UserMessageException("Не удалось подготовить восстановленную базу к работе.", exception);
        }
    }

    private void replaceCurrent(String restored, String previous, String username, String password) {
        try (Connection connection = session.connect("postgres", username, password)) {
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                var driver = connection.unwrap(PGConnection.class);
                String current = driver.escapeIdentifier(session.database());
                statement.execute("SET LOCAL lock_timeout = '5s'");
                statement.execute("ALTER DATABASE " + current + " ALLOW_CONNECTIONS false");
                checkReplication(connection);
                statement.execute("ALTER DATABASE " + current + " RENAME TO " + driver.escapeIdentifier(previous));
                statement.execute("ALTER DATABASE " + driver.escapeIdentifier(restored) + " RENAME TO " + current);
                connection.commit();
            } catch (SQLException | RuntimeException exception) {
                try {
                    connection.rollback();
                } catch (SQLException rollback) {
                    exception.addSuppressed(rollback);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            String message = "Не удалось подтвердить переключение рабочей базы. Обновите данные перед повторной попыткой.";
            if ("55006".equals(exception.getSQLState()) || "55P03".equals(exception.getSQLState())) {
                message = "Рабочая база сейчас используется. Закройте другие подключения и повторите замену.";
            }
            throw new UserMessageException(message, exception);
        }
    }

    public String replicationStatus() {
        requireAdmin();
        return repository.replicationStatus();
    }

    @Transactional
    public void demonstrateDdl() {
        requireAdmin();
        repository.demonstrateDdl();
    }

    private List<String> postgresCommand(String tool, String username, String database) {
        return new ArrayList<>(List.of(postgresBin.resolve(tool).toString(), "-h", session.host(), "-p",
                String.valueOf(session.port()), "-U", username, "-w", "-d", database));
    }

    private Map<String, String> postgresEnvironment(String password) {
        return Map.of("PGPASSWORD", password, "PGCLIENTENCODING", "UTF8");
    }

    private String run(List<String> arguments, Map<String, String> environment) throws IOException, InterruptedException {
        Path output = Files.createTempFile("translations_", ".log");
        try {
            ProcessBuilder builder = new ProcessBuilder(arguments)
                    .redirectErrorStream(true)
                    .redirectOutput(output.toFile());
            builder.environment().putAll(environment);
            Process process = builder.start();
            try {
                process.getOutputStream().close();
                if (!process.waitFor(10, TimeUnit.MINUTES)) {
                    throw new IOException("Утилита не завершилась за 10 минут.");
                }
                String text = Files.readString(output, StandardCharsets.UTF_8).strip();
                if (process.exitValue() != 0) {
                    throw new IOException(text.isEmpty() ? "Утилита вернула код " + process.exitValue() : text);
                }
                return text;
            } finally {
                if (process.isAlive()) {
                    process.destroyForcibly().waitFor();
                }
            }
        } finally {
            Files.deleteIfExists(output);
        }
    }

    private void requireAdmin() {
        if (!session.isAdmin()) {
            throw new UserMessageException("Это действие доступно администратору.");
        }
    }
}
