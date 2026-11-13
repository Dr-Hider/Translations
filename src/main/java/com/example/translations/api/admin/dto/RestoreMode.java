package com.example.translations.api.admin.dto;

public enum RestoreMode {
    TEST_DATABASE("Создать тестовую базу"),
    REPLACE_CURRENT("Заменить рабочую базу");

    private final String title;

    RestoreMode(String title) {
        this.title = title;
    }

    @Override
    public String toString() {
        return title;
    }
}
