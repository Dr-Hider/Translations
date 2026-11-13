package com.example.translations.api.data.service;

import com.example.translations.api.exception.UserMessageException;

import com.example.translations.api.data.dto.Column;
import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.data.dto.TableResponse;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.repository.DataRepository;
import org.springframework.stereotype.Service;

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
        return repository.create(relation, validate(relation, fields));
    }

    public void update(Relation relation, long id, Map<String, Object> fields) {
        Map<String, Object> changes = validate(relation, fields);
        if (!changes.isEmpty() && repository.update(relation, id, changes) == 0) {
            throw new UserMessageException("Эта запись уже удалена. Обновите список.");
        }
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
