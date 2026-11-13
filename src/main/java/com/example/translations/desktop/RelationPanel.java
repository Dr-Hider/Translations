package com.example.translations.desktop;

import com.example.translations.api.data.dto.Column;
import com.example.translations.api.data.dto.TableResponse;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;
import java.util.Map;

final class RelationPanel extends JPanel {
    private final DesktopWindow window;
    private final DataService service;
    private final boolean admin;
    private final JComboBox<Relation> relations;
    private final JTable table = new JTable();
    private final JButton add = new JButton("Добавить");
    private final JButton edit = new JButton("Изменить");
    private final JButton delete = new JButton("Удалить");
    private final JButton previous = new JButton("Назад");
    private final JButton next = new JButton("Далее");
    private final JLabel pageLabel = new JLabel();
    private final JLabel name = new JLabel();
    private List<Column> columns = List.of();
    private List<Map<String, Object>> rows = List.of();
    private boolean more;
    private int page;

    RelationPanel(DesktopWindow window, DataService service, boolean admin, Relation... choices) {
        super(new BorderLayout(0, 8));
        this.window = window;
        this.service = service;
        this.admin = admin;
        this.relations = new JComboBox<>(choices);

        setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));
        JButton reload = new JButton("Обновить");
        JButton details = new JButton("Открыть запись");
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        controls.add(relations);
        controls.add(reload);
        controls.add(details);
        if (admin) {
            controls.add(add);
            controls.add(edit);
            controls.add(delete);
        }
        name.setForeground(UIManager.getColor("Label.disabledForeground"));
        controls.add(name);
        add(controls, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        table.setRowHeight(25);
        table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Object.class, new DefaultTableCellRenderer() {
            @Override
            protected void setValue(Object value) {
                setText(value == null ? "—" : RecordEditor.display(value));
            }
        });
        add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel paging = new JPanel(new FlowLayout(FlowLayout.RIGHT, 7, 0));
        paging.add(previous);
        paging.add(pageLabel);
        paging.add(next);
        add(paging, BorderLayout.SOUTH);
        setModel(new TableResponse(List.of(), List.of()));
        relations.addActionListener(event -> {
            page = 0;
            setModel(new TableResponse(List.of(), List.of()));
            reload();
        });
        reload.addActionListener(event -> reload());
        details.addActionListener(event -> {
            Map<String, Object> record = selected();
            if (record != null) {
                StringBuilder text = new StringBuilder();
                for (Column column : columns) {
                    text.append(RecordEditor.label(column.name())).append("  ")
                            .append(RecordEditor.display(record.get(column.name()))).append('\n');
                }
                Dialogs.showText(window, "Запись · " + relation(), text.toString());
            }
        });
        add.addActionListener(event -> edit(null));
        edit.addActionListener(event -> {
            Map<String, Object> record = selected();
            if (record != null) {
                edit(record);
            }
        });
        delete.addActionListener(event -> delete());
        previous.addActionListener(event -> load(page - 1));
        next.addActionListener(event -> load(page + 1));
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
    }

    void reload() {
        load(page);
    }

    void showRelation(Relation relation) {
        if (relation == relation()) {
            load(0);
        } else {
            relations.setSelectedItem(relation);
        }
    }

    private Relation relation() {
        return (Relation) relations.getSelectedItem();
    }

    private void load(int requested) {
        Relation relation = relation();
        window.run("Загрузка · " + relation, () -> service.getPage(relation, requested), result -> {
            if (result.rows().isEmpty() && requested > 0) {
                load(requested - 1);
                return;
            }
            page = requested;
            setModel(result);
        });
    }

    private void setModel(TableResponse response) {
        columns = response.columns();
        more = response.rows().size() > DataService.PAGE_SIZE;
        rows = more ? response.rows().subList(0, DataService.PAGE_SIZE) : response.rows();
        String[] headers = columns.stream().map(column -> RecordEditor.label(column.name())).toArray(String[]::new);
        DefaultTableModel model = new DefaultTableModel(headers, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (Map<String, Object> row : rows) {
            model.addRow(columns.stream().map(column -> row.get(column.name())).toArray());
        }
        table.setModel(model);
        for (int i = 0; i < headers.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(Math.max(104, headers[i].length() * 8 + 24));
        }
        name.setText(relation().qualifiedName());
        pageLabel.setText("Страница " + (page + 1));
        updateButtons();
    }

    private void updateButtons() {
        boolean canEdit = admin && relation().editable() && !columns.isEmpty();
        add.setEnabled(canEdit);
        edit.setEnabled(canEdit && table.getSelectedRow() >= 0);
        delete.setEnabled(canEdit && table.getSelectedRow() >= 0);
        previous.setEnabled(page > 0);
        next.setEnabled(more);
    }

    private Map<String, Object> selected() {
        int index = table.getSelectedRow();
        if (index < 0) {
            window.notice("Выберите строку таблицы.");
            return null;
        }
        return rows.get(table.convertRowIndexToModel(index));
    }

    private void edit(Map<String, Object> record) {
        Relation relation = relation();
        Map<String, Object> changes = RecordEditor.edit(window, relation, columns, record);
        if (changes == null || record != null && changes.isEmpty()) {
            return;
        }
        window.run("Сохранение…", () -> {
            if (record == null) {
                service.create(relation, changes);
            } else {
                service.update(relation, id(record), changes);
            }
            return service.getPage(relation, record == null ? 0 : page);
        }, result -> {
            if (record == null) {
                page = 0;
            }
            setModel(result);
            window.notice("Запись сохранена.");
        });
    }

    private void delete() {
        Map<String, Object> record = selected();
        if (record == null) {
            return;
        }
        Relation relation = relation();
        long id = id(record);
        if (JOptionPane.showConfirmDialog(window, "Удалить запись №" + id + " из раздела «" + relation + "»?",
                "Удаление записи", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            window.run("Удаление…", () -> {
                service.delete(relation, id);
                return service.getPage(relation, page);
            }, result -> {
                if (result.rows().isEmpty() && page > 0) {
                    load(page - 1);
                } else {
                    setModel(result);
                    window.notice("Запись удалена.");
                }
            });
        }
    }

    private long id(Map<String, Object> record) {
        return ((Number) record.get(relation().key())).longValue();
    }
}
