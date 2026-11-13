package com.example.translations.api.admin.dto;

public enum RestoreMode {
    TEST_DATABASE("Создать тестовую базу"),
    REPLACE_CURRENT("Перезаписать рабочие данные");

    private final String title;

    RestoreMode(String title) {
        this.title = title;
    }

    @Override
    public String toString() {
        return title;
    }
}
