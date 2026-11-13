package com.example.translations.api.admin.dto;

public record BackupScheduleStatus(BackupSchedule schedule, String state, String nextRun, String lastResult) {
}
