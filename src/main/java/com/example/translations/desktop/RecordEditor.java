package com.example.translations.desktop;

import com.example.translations.api.exception.UserMessageException;

import com.example.translations.api.data.dto.Column;
import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class RecordEditor {
    private static final Map<String, Relation> REFERENCES = Map.ofEntries(
            Map.entry("client_id", Relation.CLIENTS), Map.entry("lead_id", Relation.LEADS),
            Map.entry("notary_id", Relation.NOTARIES), Map.entry("translation_type_id", Relation.TYPES),
            Map.entry("original_language_id", Relation.LANGUAGES), Map.entry("language_id", Relation.LANGUAGES),
            Map.entry("input_format_id", Relation.FORMATS), Map.entry("output_format_id", Relation.FORMATS),
            Map.entry("order_id", Relation.ORDERS), Map.entry("translator_id", Relation.TRANSLATORS)
    );
    private static final Map<String, String> REFERENCE_LABELS = Map.ofEntries(
            Map.entry("client_id", "Заказчик"), Map.entry("lead_id", "Руководитель"),
            Map.entry("notary_id", "Нотариус"), Map.entry("translation_type_id", "Вид перевода"),
            Map.entry("original_language_id", "Язык оригинала"), Map.entry("language_id", "Язык перевода"),
            Map.entry("input_format_id", "Входной формат"), Map.entry("output_format_id", "Выходной формат"),
            Map.entry("order_id", "Заказ"), Map.entry("translator_id", "Переводчик")
    );
    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("order_id", "Номер заказа"), Map.entry("last_name", "Фамилия"),
            Map.entry("first_name", "Имя"), Map.entry("middle_name", "Отчество"), Map.entry("email", "Эл. почта"),
            Map.entry("address", "Адрес"), Map.entry("is_vip", "VIP"), Map.entry("is_legal_entity", "Юр. лицо"),
            Map.entry("company_name", "Компания"), Map.entry("bank_name", "Банк"), Map.entry("phone", "Телефон"),
            Map.entry("info", "Квалификация"), Map.entry("language_name", "Язык"), Map.entry("type_name", "Вид перевода"),
            Map.entry("format_name", "Формат"), Map.entry("words_count", "Количество слов"),
            Map.entry("request_date", "Дата запроса"), Map.entry("planned_end_date", "Плановая дата"),
            Map.entry("real_end_date", "Фактическая дата"), Map.entry("is_difficult", "Сложный"),
            Map.entry("price", "Стоимость"), Map.entry("notes", "Примечания"), Map.entry("status", "Статус"),
            Map.entry("client_name", "Заказчик"), Map.entry("client_email", "Почта заказчика"),
            Map.entry("project_lead", "Руководитель"), Map.entry("notary", "Нотариус"),
            Map.entry("translation_type", "Вид перевода"), Map.entry("original_language", "Язык оригинала"),
            Map.entry("target_languages", "Языки перевода"), Map.entry("target_language", "Язык перевода"),
            Map.entry("input_format", "Входной формат"), Map.entry("output_format", "Выходной формат"),
            Map.entry("translator_name", "Переводчик"), Map.entry("total_orders", "Всего заказов"),
            Map.entry("completed_orders", "Завершено"), Map.entry("active_orders", "В работе"),
            Map.entry("overdue_orders", "Просрочено"), Map.entry("total_words", "Всего слов"),
            Map.entry("active_words", "Слов в работе"), Map.entry("total_order_value", "Общая стоимость"),
            Map.entry("overdue_duration", "Длительность просрочки"),
            Map.entry("happened_at", "Время"), Map.entry("username", "Пользователь"),
            Map.entry("table_name", "Раздел"), Map.entry("operation", "Действие"),
            Map.entry("command_tag", "Действие"), Map.entry("object_type", "Категория"),
            Map.entry("object_identity", "Что изменилось")
    );

    private RecordEditor() {
    }

    static String label(String name) {
        return LABELS.getOrDefault(name, REFERENCE_LABELS.getOrDefault(name, "Поле"));
    }

    static String display(Object value) {
        if (value instanceof Boolean flag) {
            return flag ? "Да" : "Нет";
        }
        if (value instanceof Timestamp date) {
            return DesktopStyle.date(date.toLocalDateTime());
        }
        return value == null ? "" : value.toString();
    }

    private static String inputValue(Object value) {
        if (value instanceof Timestamp date) {
            return date.toLocalDateTime().toString().replace('T', ' ');
        }
        return display(value);
    }

    static void open(DesktopWindow window, DataService service, Relation relation, Long id,
                     java.util.function.LongConsumer saved) {
        window.run("Подготовка формы…", () -> {
            List<Column> columns = service.getColumns(relation);
            Map<Relation, List<RecordOption>> options = new EnumMap<>(Relation.class);
            for (Column column : columns) {
                Relation reference = REFERENCES.get(column.name());
                if (!column.name().equals(relation.key()) && reference != null) {
                    options.computeIfAbsent(reference, service::getOptions);
                }
            }
            if (relation == Relation.TRANSLATORS) {
                options.put(Relation.LANGUAGES, service.getOptions(Relation.LANGUAGES));
            }
            return new FormData(columns, options, id == null ? null : service.getRecord(relation, id));
        }, form -> {
            Map<String, Object> values = edit(window, relation, form);
            if (values != null && (id == null || !values.isEmpty())) {
                window.run("Сохранение…", () -> {
                    if (id == null) {
                        return service.create(relation, values);
                    }
                    service.update(relation, id, values);
                    return id;
                }, saved::accept);
            }
        });
    }

    private static Map<String, Object> edit(Component parent, Relation relation, FormData data) {
        JPanel form = Dialogs.form();
        Map<String, Object> row = data.row();
        Map<Column, JComponent> editors = new LinkedHashMap<>();
        Map<String, JLabel> labels = new LinkedHashMap<>();
        int index = 0;
        for (Column column : data.columns()) {
            if (column.name().equals(relation.key())) {
                continue;
            }
            Object initial = row == null ? null : row.get(column.name());
            JComponent input;
            if ("boolean".equals(column.type())) {
                JCheckBox checkbox = new JCheckBox();
                checkbox.setSelected(Boolean.TRUE.equals(initial));
                if (relation == Relation.CLIENTS && "is_legal_entity".equals(column.name())) {
                    checkbox.addItemListener(event -> markRequiredClientFields(labels, checkbox.isSelected()));
                }
                input = checkbox;
            } else if (relation == Relation.TRANSLATORS && "info".equals(column.name())) {
                input = new QualificationEditor(data.options().get(Relation.LANGUAGES), (String) initial);
            } else if (REFERENCES.containsKey(column.name())) {
                JComboBox<RecordOption> choices = new JComboBox<>();
                choices.setPrototypeDisplayValue(new RecordOption(null, "Выберите запись из справочника"));
                choices.addItem(new RecordOption(null, column.nullable() ? "Не указано" : "Выберите…"));
                for (RecordOption option : data.options().get(REFERENCES.get(column.name()))) {
                    choices.addItem(option);
                    if (initial instanceof Number number && option.id() == number.longValue()) {
                        choices.setSelectedItem(option);
                    }
                }
                input = choices;
            } else {
                JTextField field = new JTextField(inputValue(initial), 27);
                if ("timestamp without time zone".equals(column.type())) {
                    field.setToolTipText("ГГГГ-ММ-ДД ЧЧ:ММ[:СС]");
                }
                input = field;
            }
            editors.put(column, input);
            String label = fieldLabel(column.name());
            if (!column.nullable() && column.defaultValue() == null && !"boolean".equals(column.type())) {
                label += " *";
            }
            labels.put(column.name(), Dialogs.field(form, index++, label, input));
        }
        if (relation == Relation.CLIENTS) {
            markRequiredClientFields(labels, row != null && Boolean.TRUE.equals(row.get("is_legal_entity")));
        }

        JPanel dialog = new JPanel(new BorderLayout(0, 6));
        JScrollPane scroll = new JScrollPane(form);
        scroll.setBorder(null);
        scroll.setPreferredSize(new Dimension(Math.max(550, form.getPreferredSize().width + 26),
                Math.min(form.getPreferredSize().height + 8, 510)));
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        dialog.add(scroll, BorderLayout.CENTER);
        if (relation == Relation.ORDERS) {
            dialog.add(new JLabel("Дата и время · ГГГГ-ММ-ДД ЧЧ:ММ. Дата запроса по умолчанию — сегодня."),
                    BorderLayout.SOUTH);
        }
        String title = relation == Relation.ORDERS
                ? row == null ? "Новый заказ" : "Заказ № " + row.get(relation.key()) + " · редактирование"
                : (row == null ? "Новая запись · " : "Изменение · ") + relation;

        while (JOptionPane.showOptionDialog(parent, dialog, title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new String[]{"Сохранить", "Отмена"}, "Сохранить") == 0) {
            try {
                Map<String, Object> values = read(editors, row);
                if (relation == Relation.CLIENTS) {
                    DataService.validateClientDetails(row == null ? Map.of() : row, values);
                }
                return values;
            } catch (UserMessageException exception) {
                Dialogs.showError(parent, exception);
            }
        }
        return null;
    }

    private static void markRequiredClientFields(Map<String, JLabel> labels, boolean legalEntity) {
        labels.get("company_name").setText(label("company_name") + (legalEntity ? " *" : ""));
        labels.get("last_name").setText(label("last_name") + (legalEntity ? "" : " *"));
        labels.get("first_name").setText(label("first_name") + (legalEntity ? "" : " *"));
    }

    private static Map<String, Object> read(Map<Column, JComponent> editors, Map<String, Object> row) {
        Map<String, Object> values = new LinkedHashMap<>();
        editors.forEach((column, editor) -> {
            Object oldValue = row == null ? null : row.get(column.name());
            if (editor instanceof QualificationEditor qualification) {
                if (qualification.hasChanges()) {
                    values.put(column.name(), qualification.value());
                }
                return;
            }
            if (editor instanceof JComboBox<?> choices) {
                RecordOption option = (RecordOption) choices.getSelectedItem();
                Long value = option.id();
                if (value == null && !column.nullable()) {
                    throw new UserMessageException("Выберите значение для поля «" + fieldLabel(column.name()) + "».");
                }
                if (row == null || !Objects.equals(oldValue, value)) {
                    values.put(column.name(), value);
                }
                return;
            }
            if (editor instanceof JCheckBox checkbox) {
                if (row == null || !Objects.equals(oldValue, checkbox.isSelected())) {
                    values.put(column.name(), checkbox.isSelected());
                }
                return;
            }

            String text = ((JTextField) editor).getText().strip();
            if (row != null && text.equals(inputValue(oldValue))) {
                return;
            }
            if (text.isEmpty()) {
                if (row == null && column.defaultValue() != null) {
                    return;
                }
                if (!column.nullable()) {
                    throw new UserMessageException("Заполните поле «" + label(column.name()) + "».");
                }
                values.put(column.name(), null);
                return;
            }
            try {
                values.put(column.name(), switch (column.type()) {
                    case "bigint" -> Long.valueOf(text);
                    case "integer" -> Integer.valueOf(text);
                    case "numeric" -> new BigDecimal(text.replace(',', '.'));
                    case "timestamp without time zone" -> Timestamp.valueOf(LocalDateTime.parse(text.replace(' ', 'T')));
                    default -> text;
                });
            } catch (IllegalArgumentException | java.time.DateTimeException exception) {
                throw new UserMessageException("Проверьте формат поля «" + label(column.name()) + "».");
            }
        });
        return values;
    }

    private static String fieldLabel(String name) {
        return REFERENCE_LABELS.getOrDefault(name, label(name));
    }

    private record FormData(List<Column> columns, Map<Relation, List<RecordOption>> options, Map<String, Object> row) {
    }
}
