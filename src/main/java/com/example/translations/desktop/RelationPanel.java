package com.example.translations.desktop;

import com.example.translations.api.data.dto.TableResponse;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.UserProfile;
import org.springframework.dao.DataIntegrityViolationException;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.List;
import java.util.Map;

final class RelationPanel extends JPanel {
    private final DesktopWindow window;
    private final DataService service;
    private final UserProfile profile;
    private final JComboBox<Relation> relations;
    private final JTable table = new JTable();
    private final JButton add = DesktopStyle.button("+ Добавить", true);
    private final JButton edit = DesktopStyle.button("Изменить", false);
    private final JButton delete = DesktopStyle.button("Удалить", false);
    private final JButton previous = DesktopStyle.button("Назад", false);
    private final JButton next = DesktopStyle.button("Далее", false);
    private final JLabel pageLabel = DesktopStyle.label(" ", 13, Font.PLAIN, DesktopStyle.MUTED);
    private List<String> fields = List.of();
    private List<Map<String, Object>> rows = List.of();
    private boolean more;
    private int page;

    RelationPanel(DesktopWindow window, DataService service, UserProfile profile, Relation... choices) {
        super(new BorderLayout(0, 8));
        this.window = window;
        this.service = service;
        this.profile = profile;
        this.relations = new JComboBox<>(choices);

        JButton reload = DesktopStyle.button("Обновить", false);
        JButton details = DesktopStyle.button("Открыть", false);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        if (choices.length > 1) {
            controls.add(relations);
        }
        controls.add(reload);
        controls.add(details);
        controls.add(add);
        controls.add(edit);
        controls.add(delete);
        add(controls, BorderLayout.NORTH);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        DesktopStyle.table(table);
        table.setDefaultRenderer(Object.class, DesktopStyle.cells());
        add(DesktopStyle.scroll(table), BorderLayout.CENTER);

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
                for (String field : fields) {
                    Object value = RecordPresentation.value(field, record.get(field));
                    if (value != null) {
                        text.append(RecordEditor.label(field)).append("  ")
                                .append(RecordEditor.display(value)).append('\n');
                    }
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
        fields = response.columns().isEmpty() ? List.of() : RecordPresentation.fields(relation());
        more = response.rows().size() > DataService.PAGE_SIZE;
        rows = more ? response.rows().subList(0, DataService.PAGE_SIZE) : response.rows();
        String[] headers = fields.stream().map(RecordEditor::label).toArray(String[]::new);
        DefaultTableModel model = new DefaultTableModel(headers, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (Map<String, Object> row : rows) {
            model.addRow(fields.stream().map(field -> RecordPresentation.value(field, row.get(field))).toArray());
        }
        table.setModel(model);
        table.setAutoResizeMode(headers.length > 7 ? JTable.AUTO_RESIZE_OFF : JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS);
        for (int i = 0; i < headers.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(Math.max(125, headers[i].length() * 9 + 28));
        }
        pageLabel.setText(rows.isEmpty() ? "Нет записей" : "Страница " + (page + 1) + " · " + rows.size() + " записей");
        updateButtons();
    }

    private void updateButtons() {
        Relation relation = relation();
        boolean hasSelection = !fields.isEmpty() && table.getSelectedRow() >= 0;
        add.setVisible(profile.canCreate(relation));
        edit.setVisible(profile.canEdit(relation));
        delete.setVisible(profile.canDelete(relation));
        add.setEnabled(!fields.isEmpty());
        edit.setEnabled(hasSelection);
        delete.setEnabled(hasSelection);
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
        RecordEditor.open(window, service, relation, record == null ? null : id(record),
                saved -> load(record == null ? 0 : page));
    }

    private void delete() {
        Map<String, Object> record = selected();
        if (record == null) {
            return;
        }
        Relation relation = relation();
        long id = id(record);
        String name = RecordPresentation.name(relation, record);
        String question = name.isBlank() ? "Удалить выбранную запись?" : "Удалить «" + name + "»?";
        if (JOptionPane.showConfirmDialog(window, question,
                "Удаление записи", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            window.run("Удаление…", () -> {
                try {
                    service.delete(relation, id);
                } catch (DataIntegrityViolationException exception) {
                    throw new UserMessageException("Эта запись используется в других записях. "
                            + "Сначала измените или удалите связанные записи.", exception);
                }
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
