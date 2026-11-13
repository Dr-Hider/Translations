package com.example.translations.api.admin.dto;

import java.nio.file.Path;
import java.time.LocalTime;

public record BackupSchedule(Period period, int day, LocalTime time, Path directory) {
    public enum Period {
        DAILY("Ежедневно"),
        WEEKLY("Еженедельно"),
        MONTHLY("Ежемесячно");

        private final String title;

        Period(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }
}
