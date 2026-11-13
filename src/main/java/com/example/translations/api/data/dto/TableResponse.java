package com.example.translations.api.data.dto;

import java.util.List;
import java.util.Map;

public record TableResponse(List<Column> columns, List<Map<String, Object>> rows) {
}
