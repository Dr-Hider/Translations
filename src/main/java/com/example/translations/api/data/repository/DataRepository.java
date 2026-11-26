package com.example.translations.api.data.repository;

import com.example.translations.api.data.dto.Column;
import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.data.entity.Relation;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Repository
public class DataRepository {
    private final JdbcTemplate jdbc;

    public DataRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Column> getColumns(Relation relation) {
        return jdbc.query("""
                SELECT column_name, data_type, is_nullable, column_default
                FROM information_schema.columns
                WHERE table_schema = ? AND table_name = ?
                ORDER BY ordinal_position
                """, (row, index) -> new Column(row.getString(1), row.getString(2),
                "YES".equals(row.getString(3)), row.getString(4)), relation.schema(), relation.table());
    }

    public List<Map<String, Object>> getPage(Relation relation, int limit, long offset) {
        String order = identifier(relation.key()) + " DESC";
        if (relation == Relation.TARGET_REPORT) {
            order += ", target_language";
        }
        String source = switch (relation) {
            case PARTICIPANTS -> """
                    (SELECT p.*, d.client_name, concat_ws(' ', t.last_name, t.first_name, t.middle_name) AS translator_name
                     FROM public.order_participants p JOIN public.order_details d USING (order_id)
                     JOIN public.translators t USING (translator_id)) AS assignments
                    """;
            case TARGETS -> """
                    (SELECT l.*, d.client_name, d.original_language, n.language_name AS target_language
                     FROM public.order_target_languages l JOIN public.order_details d USING (order_id)
                     JOIN public.languages n USING (language_id)) AS languages
                    """;
            default -> relation.qualifiedName();
        };
        return jdbc.queryForList("SELECT * FROM " + source
                + " ORDER BY " + order + " LIMIT ? OFFSET ?", limit, offset);
    }

    public Map<String, Object> getRecord(Relation relation, long id) {
        return getRecord(relation, id, "");
    }

    public Map<String, Object> getRecordForUpdate(Relation relation, long id) {
        return getRecord(relation, id, " FOR UPDATE");
    }

    private Map<String, Object> getRecord(Relation relation, long id, String clause) {
        return jdbc.queryForMap("SELECT * FROM " + relation.qualifiedName()
                + " WHERE " + identifier(relation.key()) + " = ?" + clause, id);
    }

    public List<RecordOption> getOptions(Relation relation) {
        String label = switch (relation) {
            case CLIENTS -> "coalesce(nullif(company_name, ''), nullif(concat_ws(' ', last_name, first_name, middle_name), ''), nullif(email, ''), 'Без имени')";
            case LEADS, TRANSLATORS, NOTARIES -> "concat_ws(' ', last_name, first_name, middle_name)";
            case LANGUAGES -> "language_name";
            case TYPES -> "type_name";
            case FORMATS -> "format_name";
            case ORDERS -> "'№' || order_id || ' · ' || coalesce(nullif(client_name, ''), 'Заказчик')";
            default -> throw new IllegalArgumentException("Для этого раздела выбор записи недоступен.");
        };
        String table = relation == Relation.ORDERS ? Relation.DETAILS.qualifiedName() : relation.qualifiedName();
        String key = identifier(relation.key());
        String order = relation == Relation.ORDERS ? key + " DESC" : "2, " + key;
        return jdbc.query("SELECT " + key + ", " + label + " FROM " + table + " ORDER BY " + order,
                (row, index) -> new RecordOption(row.getLong(1), row.getString(2)));
    }

    public long create(Relation relation, Map<String, Object> fields) {
        String prefix = "INSERT INTO " + relation.qualifiedName();
        String returning = " RETURNING " + identifier(relation.key());
        if (fields.isEmpty()) {
            return jdbc.queryForObject(prefix + " DEFAULT VALUES" + returning, Long.class);
        }

        String columns = fields.keySet().stream().map(DataRepository::identifier).collect(Collectors.joining(", "));
        String parameters = String.join(", ", Collections.nCopies(fields.size(), "?"));
        return jdbc.queryForObject(prefix + " (" + columns + ") VALUES (" + parameters + ")" + returning,
                Long.class, fields.values().toArray());
    }

    public int update(Relation relation, long id, Map<String, Object> fields) {
        String assignments = fields.keySet().stream().map(key -> identifier(key) + " = ?")
                .collect(Collectors.joining(", "));
        List<Object> arguments = new ArrayList<>(fields.values());
        arguments.add(id);
        return jdbc.update("UPDATE " + relation.qualifiedName() + " SET " + assignments
                + " WHERE " + identifier(relation.key()) + " = ?", arguments.toArray());
    }

    public int delete(Relation relation, long id) {
        return jdbc.update("DELETE FROM " + relation.qualifiedName() + " WHERE " + identifier(relation.key()) + " = ?", id);
    }

    private static String identifier(String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
