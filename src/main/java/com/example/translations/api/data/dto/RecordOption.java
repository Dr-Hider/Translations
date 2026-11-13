package com.example.translations.api.data.dto;

public record RecordOption(Long id, String label) {
    @Override
    public String toString() {
        return label;
    }
}
