package com.example.translations.api.admin.service;

import com.example.translations.api.admin.dto.BackupSchedule;
import com.example.translations.api.admin.dto.BackupScheduleStatus;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.DatabaseSession;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.Month;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class BackupScheduleService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final DatabaseSession session;
    private final Path pgDump;
    private final String taskName;

    public BackupScheduleService(DatabaseSession session,
                                 @Value("${translations.admin.postgres-bin}") String postgresBin,
                                 @Value("${translations.admin.scheduler-task}") String taskName) {
        this.session = session;
        this.pgDump = Path.of(postgresBin).toAbsolutePath().resolve("pg_dump.exe");
        this.taskName = taskName;
    }

    public Optional<BackupScheduleStatus> status() throws IOException, InterruptedException {
        String response = run("status", Map.of());
        if (response.isBlank()) {
            return Optional.empty();
        }
        String[] lines = response.split("\\R");
        if (lines.length != 4) {
            throw new IOException("Unexpected Task Scheduler response");
        }
        String[] settings = lines[0].split("\\|", 4);
        BackupSchedule schedule = new BackupSchedule(BackupSchedule.Period.valueOf(settings[0]),
                Integer.parseInt(settings[1]), LocalTime.parse(settings[2]), Path.of(decode(settings[3])));
        return Optional.of(new BackupScheduleStatus(schedule, decode(lines[1]), decode(lines[2]), decode(lines[3])));
    }

    public void save(BackupSchedule schedule, boolean existing) throws IOException, InterruptedException {
        requireAdmin();
        Path directory = schedule.directory().toAbsolutePath().normalize();
        if (!Files.isDirectory(directory) || !Files.isWritable(directory)) {
            throw new UserMessageException("Выберите папку, в которую можно сохранять копии.");
        }
        if (!Files.isRegularFile(pgDump)) {
            throw new UserMessageException("Средство создания копий не найдено. Проверьте установку PostgreSQL.");
        }
        if (schedule.period() == BackupSchedule.Period.WEEKLY && (schedule.day() < 1 || schedule.day() > 7)
                || schedule.period() == BackupSchedule.Period.MONTHLY && (schedule.day() < 1 || schedule.day() > 31)) {
            throw new UserMessageException("Выберите подходящий день копирования.");
        }

        String time = TIME.format(schedule.time());
        String description = schedule.period().name() + "|" + schedule.day() + "|" + time + "|" + encode(directory.toString());
        run(existing ? "update" : "create", Map.of(
                "DESCRIPTION", description, "TIME", time, "CALENDAR", calendar(schedule),
                "DIRECTORY", directory.toString(), "PG_DUMP", pgDump.toString(),
                "HOST", session.host(), "PORT", Integer.toString(session.port()), "DATABASE", session.database(),
                "USERNAME", session.username(), "BACKUP_SCRIPT", encode(readScript("run-backup.ps1"))
        ), session.passwordForBackup());
    }

    public void delete() throws IOException, InterruptedException {
        run("delete", Map.of());
    }

    public void start() throws IOException, InterruptedException {
        run("start", Map.of());
    }

    private String calendar(BackupSchedule schedule) {
        return switch (schedule.period()) {
            case DAILY -> "<ScheduleByDay><DaysInterval>1</DaysInterval></ScheduleByDay>";
            case WEEKLY -> "<ScheduleByWeek><WeeksInterval>1</WeeksInterval><DaysOfWeek>"
                    + element(DayOfWeek.of(schedule.day()).name()) + "</DaysOfWeek></ScheduleByWeek>";
            case MONTHLY -> "<ScheduleByMonth><DaysOfMonth><Day>" + schedule.day() + "</Day></DaysOfMonth><Months>"
                    + Arrays.stream(Month.values()).map(month -> element(month.name())).collect(Collectors.joining())
                    + "</Months></ScheduleByMonth>";
        };
    }

    private String element(String name) {
        return "<" + name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT) + "/>";
    }

    private String run(String operation, Map<String, String> settings) throws IOException, InterruptedException {
        return run(operation, settings, null);
    }

    private String run(String operation, Map<String, String> settings, String password)
            throws IOException, InterruptedException {
        requireAdmin();
        String script = readScript("manage-backup-schedule.ps1");
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        Path output = Files.createTempFile("translations-schedule-", ".log");
        try {
            ProcessBuilder command = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                    "-WindowStyle", "Hidden", "-EncodedCommand", encoded);
            command.redirectErrorStream(true).redirectOutput(output.toFile());
            Map<String, String> environment = new HashMap<>(settings);
            environment.put("NAME", taskName);
            environment.put("OPERATION", operation);
            if (password != null) {
                environment.put("PASSWORD", password);
            }
            environment.forEach((key, value) -> command.environment().put("TRANSLATIONS_TASK_" + key, value));
            Process process = command.start();
            try {
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    throw new IOException("Task Scheduler timed out");
                }
                String response = Files.readString(output, StandardCharsets.UTF_8).strip();
                if (process.exitValue() != 0) {
                    if (response.contains("Task is running.")) {
                        throw new UserMessageException("Сейчас создаётся копия. Дождитесь завершения и попробуйте снова.");
                    }
                    if (response.contains("Task name is already in use.")) {
                        throw new UserMessageException("В Windows уже есть другое задание с этим именем.");
                    }
                    throw new IOException("Task Scheduler operation failed: " + operation + "\n" + response);
                }
                return response;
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
            throw new UserMessageException("Управлять расписанием может администратор.");
        }
    }

    private String readScript(String filename) throws IOException {
        return new ClassPathResource("windows/" + filename).getContentAsString(StandardCharsets.UTF_8);
    }

    private String encode(String value) {
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    private String decode(String value) {
        return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8);
    }
}
