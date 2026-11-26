package com.example.translations.api.data.service;

import com.example.translations.api.exception.UserMessageException;

import com.example.translations.api.data.dto.Column;
import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.data.dto.TableResponse;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.repository.DataRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class DataService {
    public static final int PAGE_SIZE = 50;

    private final DataRepository repository;

    public DataService(DataRepository repository) {
        this.repository = repository;
    }

    public TableResponse getPage(Relation relation, int page) {
        List<Column> columns = repository.getColumns(relation);
        return new TableResponse(columns, repository.getPage(relation, PAGE_SIZE + 1, (long) page * PAGE_SIZE));
    }

    public Map<String, Object> getRecord(Relation relation, long id) {
        return repository.getRecord(relation, id);
    }

    public List<Column> getColumns(Relation relation) {
        return repository.getColumns(relation);
    }

    public List<RecordOption> getOptions(Relation relation) {
        return repository.getOptions(relation);
    }

    public long create(Relation relation, Map<String, Object> fields) {
        Map<String, Object> values = validate(relation, fields);
        if (relation == Relation.CLIENTS) {
            validateClientDetails(Map.of(), values);
        }
        return repository.create(relation, values);
    }

    @Transactional
    public void update(Relation relation, long id, Map<String, Object> fields) {
        Map<String, Object> changes = validate(relation, fields);
        if (changes.isEmpty()) {
            return;
        }
        if (relation == Relation.CLIENTS) {
            validateClientDetails(repository.getRecordForUpdate(relation, id), changes);
        }
        if (repository.update(relation, id, changes) == 0) {
            throw new UserMessageException("Эта запись уже удалена. Обновите список.");
        }
    }

    public static void validateClientDetails(Map<String, Object> current, Map<String, Object> changes) {
        if (Boolean.TRUE.equals(changes.getOrDefault("is_legal_entity", current.get("is_legal_entity")))) {
            if (isBlank(changes.getOrDefault("company_name", current.get("company_name")))) {
                throw new UserMessageException("Укажите название компании.");
            }
        } else if (isBlank(changes.getOrDefault("last_name", current.get("last_name")))
                || isBlank(changes.getOrDefault("first_name", current.get("first_name")))) {
            throw new UserMessageException("Укажите имя и фамилию заказчика.");
        }
    }

    private static boolean isBlank(Object value) {
        return !(value instanceof String text) || text.isBlank();
    }

    public void delete(Relation relation, long id) {
        validate(relation, Map.of());
        if (repository.delete(relation, id) == 0) {
            throw new UserMessageException("Эта запись уже удалена. Обновите список.");
        }
    }

    private Map<String, Object> validate(Relation relation, Map<String, Object> fields) {
        if (!relation.editable()) {
            throw new UserMessageException("Этот раздел доступен только для просмотра.");
        }

        Map<String, Object> values = new LinkedHashMap<>();
        for (Column column : repository.getColumns(relation)) {
            String name = column.name();
            if (!name.equals(relation.key()) && fields.containsKey(name)) {
                values.put(name, fields.get(name));
            }
        }
        if (fields.size() != values.size()) {
            throw new IllegalArgumentException("Поля записи не соответствуют структуре таблицы.");
        }
        return values;
    }
}
