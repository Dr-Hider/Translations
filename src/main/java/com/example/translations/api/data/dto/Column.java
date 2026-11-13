package com.example.translations.api.data.dto;

public record Column(String name, String type, boolean nullable, String defaultValue) {
}
