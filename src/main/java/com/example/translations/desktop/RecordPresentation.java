package com.example.translations.desktop;

import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.security.UserProfile;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class RecordPresentation {
    private RecordPresentation() {
    }

    static List<String> fields(Relation relation) {
        return switch (relation) {
            case CLIENTS -> List.of("company_name", "last_name", "first_name", "middle_name", "email",
                    "address", "is_legal_entity", "is_vip", "bank_name");
            case LEADS -> List.of("last_name", "first_name", "middle_name", "phone", "email");
            case TRANSLATORS -> List.of("last_name", "first_name", "middle_name", "info");
            case NOTARIES -> List.of("last_name", "first_name", "middle_name");
            case LANGUAGES -> List.of("language_name");
            case TYPES -> List.of("type_name");
            case FORMATS -> List.of("format_name");
            case PARTICIPANTS -> List.of("order_id", "client_name", "translator_name");
            case TARGETS -> List.of("order_id", "client_name", "original_language", "target_language");
            case DETAILS -> List.of("order_id", "client_name", "translation_type", "original_language", "target_languages",
                    "planned_end_date", "price", "project_lead", "notary", "client_email", "is_vip", "input_format",
                    "output_format", "words_count", "request_date", "real_end_date", "is_difficult", "notes");
            case STATUSES -> List.of("order_id", "status", "request_date", "planned_end_date", "real_end_date",
                    "words_count", "price", "is_difficult");
            case OVERDUE -> List.of("order_id", "client_name", "project_lead", "planned_end_date", "words_count",
                    "price", "is_difficult");
            case WORKLOAD -> List.of("translator_name", "total_orders", "active_orders", "completed_orders",
                    "overdue_orders", "total_words", "active_words", "total_order_value");
            case TARGET_REPORT -> List.of("order_id", "client_name", "original_language", "target_language",
                    "words_count", "price", "request_date", "planned_end_date", "real_end_date");
            case DML -> List.of("happened_at", "username", "table_name", "operation");
            case DDL -> List.of("happened_at", "username", "command_tag", "object_type", "object_identity");
            case ORDERS -> List.of();
        };
    }

    static Object value(String field, Object value) {
        if (value == null) {
            return null;
        }
        String text = value.toString();
        return switch (field) {
            case "order_id" -> "№ " + text;
            case "info" -> String.join(", ", text.lines().toList());
            case "price", "total_order_value" -> DesktopStyle.money((Number) value);
            case "username" -> UserProfile.forUsername(text).map(UserProfile::toString)
                    .orElse(text);
            case "table_name" -> subject(text);
            case "object_identity" -> subject(text.replaceFirst("^public\\.", ""));
            case "operation" -> switch (text) {
                case "INSERT" -> "Добавление записи";
                case "UPDATE" -> "Изменение записи";
                case "DELETE" -> "Удаление записи";
                case "TRUNCATE" -> "Очистка раздела";
                default -> "Изменение данных";
            };
            case "command_tag" -> switch (text.split(" ", 2)[0]) {
                case "CREATE" -> "Создание";
                case "ALTER" -> "Изменение";
                case "DROP" -> "Удаление";
                case "GRANT" -> "Выдача прав";
                case "REVOKE" -> "Отзыв прав";
                default -> "Настройка";
            };
            case "object_type" -> switch (text) {
                case "table", "table column" -> "Раздел данных";
                case "view" -> "Отчёт";
                case "function", "procedure", "trigger" -> "Правило обработки";
                default -> "Служебный объект";
            };
            default -> value;
        };
    }

    static String name(Relation relation, Map<String, Object> row) {
        return switch (relation) {
            case CLIENTS -> present(row, "company_name", person(row));
            case LEADS, TRANSLATORS, NOTARIES -> person(row);
            case LANGUAGES -> present(row, "language_name", "");
            case TYPES -> present(row, "type_name", "");
            case FORMATS -> present(row, "format_name", "");
            case PARTICIPANTS -> assignment(row, "translator_name");
            case TARGETS -> assignment(row, "target_language");
            default -> "";
        };
    }

    private static String assignment(Map<String, Object> row, String related) {
        return "Заказ " + value("order_id", row.get("order_id")) + " · " + present(row, related, "Не указано");
    }

    private static String person(Map<String, Object> row) {
        return String.join(" ", List.of(present(row, "last_name", ""), present(row, "first_name", ""),
                present(row, "middle_name", ""))).replaceAll(" +", " ").strip();
    }

    private static String present(Map<String, Object> row, String key, String fallback) {
        Object value = row.get(key);
        return value == null || value.toString().isBlank() ? fallback : value.toString();
    }

    private static String subject(String name) {
        if (name.startsWith("audit_demo_")) {
            return "Проверка журнала";
        }
        return Arrays.stream(Relation.values()).filter(relation -> relation.table().equals(name))
                .findFirst().map(Relation::toString).orElse("Служебный объект");
    }
}
