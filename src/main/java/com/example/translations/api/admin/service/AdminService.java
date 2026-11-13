package com.example.translations.api.admin.service;

import com.example.translations.api.admin.dto.RestoreMode;
import com.example.translations.api.admin.repository.AdminRepository;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.DatabaseSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class AdminService {
    private final DatabaseSession session;
    private final AdminRepository repository;
    private final Path postgresBin;
    private final DatabaseDataRestore dataRestore;

    public AdminService(
            DatabaseSession session,
            AdminRepository repository,
            DatabaseDataRestore dataRestore,
            @Value("${translations.admin.postgres-bin}") String postgresBin
    ) {
        this.session = session;
        this.repository = repository;
        this.dataRestore = dataRestore;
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
        boolean keepTestDatabase = false;
        Throwable failure = null;
        try {
            List<String> arguments = postgresCommand("pg_restore", username, database);
            arguments.addAll(List.of("--single-transaction", "--exit-on-error", "--no-owner",
                    "--no-publications", "--no-subscriptions", path.toAbsolutePath().toString()));
            run(arguments, environment);
            if (mode == RestoreMode.TEST_DATABASE) {
                keepTestDatabase = true;
                return database;
            }
            dataRestore.replace(database, username, new String(password));
            return session.database();
        } catch (IOException | InterruptedException | RuntimeException exception) {
            failure = exception;
            throw exception;
        } finally {
            if (!keepTestDatabase) {
                try {
                    run(List.of(postgresBin.resolve("dropdb").toString(), "-h", session.host(), "-p",
                            String.valueOf(session.port()), "-U", username, "-w", database), environment);
                } catch (IOException | InterruptedException cleanup) {
                    if (failure != null) {
                        failure.addSuppressed(cleanup);
                    } else {
                        org.slf4j.LoggerFactory.getLogger(AdminService.class)
                                .warn("Could not remove temporary restore database {}", database, cleanup);
                    }
                }
            }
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
