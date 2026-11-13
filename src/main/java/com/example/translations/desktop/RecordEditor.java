package com.example.translations.desktop;

import com.example.translations.api.data.dto.Column;
import com.example.translations.api.data.entity.Relation;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

final class RecordEditor {
    private static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("client_id", "ID заказчика"), Map.entry("lead_id", "ID руководителя"),
            Map.entry("notary_id", "ID нотариуса"), Map.entry("translator_id", "ID переводчика"),
            Map.entry("language_id", "ID языка"), Map.entry("format_id", "ID формата"),
            Map.entry("translation_type_id", "ID вида перевода"), Map.entry("order_id", "ID заказа"),
            Map.entry("participant_id", "ID участника"), Map.entry("order_target_lang_id", "ID связи"),
            Map.entry("original_language_id", "ID языка оригинала"), Map.entry("input_format_id", "ID входного формата"),
            Map.entry("output_format_id", "ID выходного формата"), Map.entry("last_name", "Фамилия"),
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
            Map.entry("overdue_duration", "Длительность просрочки")
    );

    private RecordEditor() {
    }

    static String label(String name) {
        return LABELS.getOrDefault(name, name);
    }

    static String display(Object value) {
        if (value instanceof Boolean flag) {
            return flag ? "Да" : "Нет";
        }
        return value == null ? "" : value.toString();
    }

    static Map<String, Object> edit(Component parent, Relation relation, List<Column> columns, Map<String, Object> row) {
        JPanel form = Dialogs.form();
        Map<Column, JComponent> editors = new LinkedHashMap<>();
        int index = 0;
        for (Column column : columns) {
            if (column.name().equals(relation.key())) {
                continue;
            }
            Object initial = row == null ? null : row.get(column.name());
            JComponent input;
            if ("boolean".equals(column.type())) {
                JCheckBox checkbox = new JCheckBox();
                checkbox.setSelected(Boolean.TRUE.equals(initial));
                input = checkbox;
            } else {
                JTextField field = new JTextField(display(initial), 27);
                if ("timestamp without time zone".equals(column.type())) {
                    field.setToolTipText("ГГГГ-ММ-ДД ЧЧ:ММ[:СС]");
                }
                input = field;
            }
            editors.put(column, input);
            String label = label(column.name());
            if (!column.nullable() && column.defaultValue() == null && !"boolean".equals(column.type())) {
                label += " *";
            }
            Dialogs.field(form, index++, label, input);
        }

        JPanel dialog = new JPanel(new BorderLayout(0, 6));
        JScrollPane scroll = new JScrollPane(form);
        scroll.setBorder(null);
        scroll.setPreferredSize(new Dimension(500, Math.min(form.getPreferredSize().height + 8, 480)));
        dialog.add(scroll, BorderLayout.CENTER);
        if (relation == Relation.ORDERS) {
            dialog.add(new JLabel("Даты: ГГГГ-ММ-ДД ЧЧ:ММ[:СС]. Пустая дата запроса при создании — текущее время."),
                    BorderLayout.SOUTH);
        }
        String title = (row == null ? "Новая запись · " : "Изменение · ") + relation;

        while (JOptionPane.showConfirmDialog(parent, dialog, title, JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            try {
                return read(editors, row);
            } catch (IllegalArgumentException exception) {
                Dialogs.showError(parent, exception);
            }
        }
        return null;
    }

    private static Map<String, Object> read(Map<Column, JComponent> editors, Map<String, Object> row) {
        Map<String, Object> values = new LinkedHashMap<>();
        editors.forEach((column, editor) -> {
            Object oldValue = row == null ? null : row.get(column.name());
            if (editor instanceof JCheckBox checkbox) {
                if (row == null || !Objects.equals(oldValue, checkbox.isSelected())) {
                    values.put(column.name(), checkbox.isSelected());
                }
                return;
            }

            String text = ((JTextField) editor).getText().strip();
            if (row != null && text.equals(display(oldValue))) {
                return;
            }
            if (text.isEmpty()) {
                if (row == null && column.defaultValue() != null) {
                    return;
                }
                if (!column.nullable()) {
                    throw new IllegalArgumentException("Заполните поле «" + label(column.name()) + "».");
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
                throw new IllegalArgumentException("Проверьте формат поля «" + label(column.name()) + "».");
            }
        });
        return values;
    }
}
