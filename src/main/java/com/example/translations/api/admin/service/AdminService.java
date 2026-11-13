package com.example.translations.api.admin.service;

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
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class AdminService {
    private final DatabaseSession session;
    private final AdminRepository repository;
    private final Path postgresBin;
    private final String schedulerTask;

    public AdminService(
            DatabaseSession session,
            AdminRepository repository,
            @Value("${translations.admin.postgres-bin}") String postgresBin,
            @Value("${translations.admin.scheduler-task}") String schedulerTask
    ) {
        this.session = session;
        this.repository = repository;
        this.postgresBin = Path.of(postgresBin);
        this.schedulerTask = schedulerTask;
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
        try {
            List<String> arguments = postgresCommand("pg_restore", username, database);
            arguments.addAll(List.of("--single-transaction", "--exit-on-error", "--no-owner",
                    "--no-publications", "--no-subscriptions", path.toAbsolutePath().toString()));
            run(arguments, environment);
            return database;
        } catch (IOException | InterruptedException exception) {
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

    public String schedulerStatus() throws IOException, InterruptedException {
        requireAdmin();
        String script = """
                [Console]::OutputEncoding = [Text.Encoding]::UTF8
                $ErrorActionPreference = 'Stop'
                $task = Get-ScheduledTask -TaskName $env:TRANSLATIONS_BACKUP_TASK
                $info = Get-ScheduledTaskInfo -InputObject $task
                $state = switch ($task.State) {
                    'Ready' { 'Включено' }
                    'Running' { 'Выполняется' }
                    'Disabled' { 'Выключено' }
                    default { 'Состояние неизвестно' }
                }
                $next = if ($info.NextRunTime.Year -gt 2000) { $info.NextRunTime.ToString('dd.MM.yyyy HH:mm') }
                        else { 'Не запланирован' }
                $last = if ($info.LastRunTime.Year -le 2000) { 'Ещё не запускалось' }
                        elseif ($task.State -eq 'Running') { 'Выполняется' }
                        elseif ($info.LastTaskResult -eq 0) { 'Копия создана' }
                        else { 'Копию создать не удалось' }
                "Расписание: $state"
                "Следующий запуск: $next"
                "Последний результат: $last"
                """;
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        return run(List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded),
                Map.of("TRANSLATIONS_BACKUP_TASK", schedulerTask));
    }

    public void runScheduledBackup() throws IOException, InterruptedException {
        requireAdmin();
        run(List.of("schtasks.exe", "/Run", "/TN", schedulerTask), Map.of());
    }

    public void openScheduler() throws IOException {
        requireAdmin();
        new ProcessBuilder("mmc.exe", "taskschd.msc").start();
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
                var charset = environment.isEmpty() && arguments.getFirst().equals("schtasks.exe")
                        ? java.nio.charset.Charset.forName(System.getProperty("native.encoding", "UTF-8"))
                        : StandardCharsets.UTF_8;
                String text = Files.readString(output, charset).strip();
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
