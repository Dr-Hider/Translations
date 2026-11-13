package com.example.translations.desktop;

import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.order.dto.OrderFilter;
import com.example.translations.api.order.dto.OrderPage;
import com.example.translations.api.order.dto.OrderSummary;
import com.example.translations.api.order.service.OrderService;
import com.example.translations.api.security.UserProfile;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.function.Consumer;

final class OrdersPanel extends JPanel {
    private static final int SIZE = OrderService.PAGE_SIZE;
    private final DesktopWindow window;
    private final DataService data;
    private final OrderService orders;
    private final UserProfile profile;
    private final JTable table = new JTable();
    private final JTextField search = new JTextField(20);
    private final JComboBox<OrderFilter> filter = new JComboBox<>(OrderFilter.values());
    private final JLabel total = metricValue();
    private final JLabel active = metricValue();
    private final JLabel overdue = metricValue();
    private final JLabel completed = metricValue();
    private final JLabel range = DesktopStyle.label(" ", 13, Font.PLAIN, DesktopStyle.MUTED);
    private final JButton previous = DesktopStyle.button("Назад", false);
    private final JButton next = DesktopStyle.button("Далее", false);
    private final JPanel detail = DesktopStyle.surface(new BorderLayout());
    private final CardLayout listLayout = new CardLayout();
    private final JPanel list = new JPanel(listLayout);
    private List<OrderSummary> visible = List.of();
    private int page;
    private boolean more;

    OrdersPanel(DesktopWindow window, DataService data, OrderService orders, UserProfile profile) {
        super(new BorderLayout(0, 17));
        this.window = window;
        this.data = data;
        this.orders = orders;
        this.profile = profile;
        add(summary(), BorderLayout.NORTH);

        DesktopStyle.table(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, DesktopStyle.cells());
        table.getSelectionModel().addListSelectionListener(event -> {
            if (!event.getValueIsAdjusting()) {
                showDetail();
            }
        });
        table.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getClickCount() == 2 && selected() != null) {
                    if (profile.canEdit(Relation.ORDERS)) {
                        edit(selected().id());
                    } else {
                        open(selected());
                    }
                }
            }
        });
        list.add(DesktopStyle.scroll(table), "rows");
        JPanel empty = DesktopStyle.surface(new GridBagLayout());
        empty.add(DesktopStyle.label("Заказы не найдены", 16, Font.BOLD, DesktopStyle.MUTED));
        list.add(empty, "empty");

        JPanel register = new JPanel(new BorderLayout(0, 10));
        register.add(toolbar(), BorderLayout.NORTH);
        register.add(list, BorderLayout.CENTER);
        register.add(pagination(), BorderLayout.SOUTH);

        JPanel body = new JPanel(new BorderLayout(15, 0));
        body.add(register, BorderLayout.CENTER);
        detail.setPreferredSize(new Dimension(282, 1));
        body.add(detail, BorderLayout.EAST);
        add(body, BorderLayout.CENTER);
        previous.setEnabled(false);
        next.setEnabled(false);
        showDetail();
    }

    void reload() {
        load(page, selected() == null ? null : selected().id());
    }

    private JPanel summary() {
        JPanel cards = new JPanel(new GridLayout(1, 4, 12, 0));
        cards.add(metric("Всего заказов", total, OrderFilter.ALL));
        cards.add(metric("В работе", active, OrderFilter.ACTIVE));
        cards.add(metric("Просрочено", overdue, OrderFilter.OVERDUE));
        cards.add(metric("Завершено", completed, OrderFilter.COMPLETED));
        return cards;
    }

    private static JLabel metricValue() {
        return DesktopStyle.label("—", 28, Font.BOLD, DesktopStyle.INK);
    }

    private JPanel metric(String title, JLabel value, OrderFilter choice) {
        JPanel card = DesktopStyle.surface(new BorderLayout(0, 1));
        card.setBorder(BorderFactory.createCompoundBorder(card.getBorder(),
                BorderFactory.createEmptyBorder(11, 14, 11, 14)));
        if (choice == OrderFilter.OVERDUE) {
            value.setForeground(DesktopStyle.RED);
        }
        card.add(DesktopStyle.label(title, 13, Font.BOLD, DesktopStyle.MUTED), BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    private JPanel toolbar() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 0));
        search.setToolTipText("Поиск по номеру, заказчику, языку или примечанию");
        search.getAccessibleContext().setAccessibleName("Поиск заказов");
        search.addActionListener(event -> load(0, null));
        filter.addActionListener(event -> load(0, null));
        row.add(DesktopStyle.label("Поиск", 13, Font.BOLD, DesktopStyle.MUTED));
        row.add(search);
        row.add(action("Найти", false, () -> load(0, null)));
        row.add(filter);
        row.add(action("Обновить", false, this::reload));
        if (profile.canCreate(Relation.ORDERS)) {
            row.add(action("+ Новый заказ", true, () -> edit(null)));
        }
        return row;
    }

    private JPanel pagination() {
        JPanel row = new JPanel(new BorderLayout());
        row.add(range, BorderLayout.WEST);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        previous.addActionListener(event -> load(page - 1, null));
        next.addActionListener(event -> load(page + 1, null));
        buttons.add(previous);
        buttons.add(next);
        row.add(buttons, BorderLayout.EAST);
        return row;
    }

    private void load(int requested, Long preferred) {
        String query = search.getText();
        OrderFilter choice = (OrderFilter) filter.getSelectedItem();
        window.run("Загрузка заказов…", () -> orders.getPage(query, choice, requested), result -> {
            if (result.orders().isEmpty() && requested > 0) {
                load(requested - 1, preferred);
                return;
            }
            page = requested;
            render(result, preferred);
        });
    }

    private void render(OrderPage result, Long preferred) {
        total.setText(Long.toString(result.total()));
        active.setText(Long.toString(result.active()));
        overdue.setText(Long.toString(result.overdue()));
        completed.setText(Long.toString(result.completed()));
        more = result.orders().size() > SIZE;
        visible = result.orders().subList(0, Math.min(result.orders().size(), SIZE));

        DefaultTableModel model = new DefaultTableModel(
                new String[]{"Заказ", "Заказчик", "Языки", "Статус", "Срок", "Стоимость"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (OrderSummary order : visible) {
            model.addRow(new Object[]{"№ " + order.id(), client(order), route(order), order.status(),
                    DesktopStyle.shortDate(order.deadline()), DesktopStyle.money(order.price())});
        }
        table.setModel(model);
        table.getColumnModel().getColumn(0).setMaxWidth(74);
        table.getColumnModel().getColumn(1).setPreferredWidth(145);
        table.getColumnModel().getColumn(2).setPreferredWidth(180);
        table.getColumnModel().getColumn(3).setPreferredWidth(104);
        table.getColumnModel().getColumn(4).setPreferredWidth(122);
        table.getColumnModel().getColumn(5).setPreferredWidth(80);
        table.getColumnModel().getColumn(3).setCellRenderer(statusRenderer());
        listLayout.show(list, visible.isEmpty() ? "empty" : "rows");
        range.setText(visible.isEmpty() ? "Нет записей" : "Показаны " + ((long) page * SIZE + 1)
                + "–" + ((long) page * SIZE + visible.size()));
        previous.setEnabled(page > 0);
        next.setEnabled(more);
        if (!visible.isEmpty()) {
            int selected = 0;
            for (int index = 0; index < visible.size(); index++) {
                if (preferred != null && preferred == visible.get(index).id()) {
                    selected = index;
                    break;
                }
            }
            table.setRowSelectionInterval(selected, selected);
        }
        showDetail();
    }

    private javax.swing.table.TableCellRenderer statusRenderer() {
        return (table, value, selected, focus, row, column) -> {
            JPanel cell = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 9));
            cell.setBackground(selected ? DesktopStyle.BLUE_LIGHT : DesktopStyle.WHITE);
            cell.add(status(String.valueOf(value)));
            return cell;
        };
    }

    private JLabel status(String text) {
        Color foreground;
        Color background;
        switch (text) {
            case "В работе" -> {
                foreground = DesktopStyle.BLUE;
                background = DesktopStyle.BLUE_LIGHT;
            }
            case "Просрочен" -> {
                foreground = DesktopStyle.RED;
                background = new Color(0xFBEAEC);
            }
            case "Завершён" -> {
                foreground = DesktopStyle.GREEN;
                background = new Color(0xE7F6EE);
            }
            default -> {
                foreground = DesktopStyle.AMBER;
                background = new Color(0xFFF3DE);
            }
        }
        JLabel badge = DesktopStyle.label("Ожидает выполнения".equals(text) ? "Ожидает" : text,
                12, Font.BOLD, foreground);
        badge.setBorder(BorderFactory.createEmptyBorder(3, 7, 3, 7));
        badge.setOpaque(true);
        badge.setBackground(background);
        return badge;
    }

    private OrderSummary selected() {
        int row = table.getSelectedRow();
        return row >= 0 && row < visible.size() ? visible.get(row) : null;
    }

    private void showDetail() {
        detail.removeAll();
        JPanel card = new JPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBackground(DesktopStyle.WHITE);
        card.setBorder(BorderFactory.createEmptyBorder(15, 15, 16, 15));
        OrderSummary order = selected();
        if (order == null) {
            line(card, "Карточка заказа", 18, Font.BOLD, DesktopStyle.INK);
            line(card, "Выберите заказ в списке", 13, Font.PLAIN, DesktopStyle.MUTED);
        } else {
            line(card, "Заказ № " + order.id(), 23, Font.BOLD, DesktopStyle.INK);
            JLabel status = status(order.status());
            status.setAlignmentX(Component.LEFT_ALIGNMENT);
            card.add(Box.createVerticalStrut(5));
            card.add(status);
            fact(card, "Заказчик", client(order));
            fact(card, "Языки", route(order));
            fact(card, "Срок", DesktopStyle.date(order.deadline()));
            fact(card, "Стоимость", DesktopStyle.money(order.price()));
            if (order.difficult()) {
                line(card, "Повышенная сложность", 12, Font.BOLD, DesktopStyle.AMBER);
            }
            if (order.notes() != null && !order.notes().isBlank()) {
                fact(card, "Примечание", order.notes());
            }
            card.add(Box.createVerticalStrut(11));
            addAction(card, "Открыть карточку", false, () -> open(order));
            if (profile.canEdit(Relation.ORDERS)) {
                addAction(card, "Изменить заказ", false, () -> edit(order.id()));
                boolean open = !"Завершён".equals(order.status());
                if (open) {
                    addAction(card, "Назначить переводчиков", true, () -> assign(order));
                    addAction(card, "Добавить язык", false, () -> addLanguage(order));
                }
                boolean canDelete = profile.canDelete(Relation.ORDERS);
                if (open || canDelete) {
                    JButton more = DesktopStyle.button("Другие действия", false);
                    more.setAlignmentX(Component.LEFT_ALIGNMENT);
                    more.addActionListener(event -> {
                        JPopupMenu menu = new JPopupMenu();
                        if (open) {
                            menu.add(menuItem("Передать заказ", () -> transfer(order)));
                            menu.add(menuItem("Завершить заказ", () -> complete(order)));
                        }
                        if (canDelete) {
                            if (open) {
                                menu.addSeparator();
                            }
                            menu.add(menuItem("Удалить заказ", () -> delete(order)));
                        }
                        menu.show(more, 0, more.getHeight());
                    });
                    card.add(more);
                }
            }
        }
        JScrollPane scroll = new JScrollPane(card);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        detail.add(scroll, BorderLayout.CENTER);
        detail.revalidate();
        detail.repaint();
    }

    private void fact(JPanel card, String label, String value) {
        card.add(Box.createVerticalStrut(8));
        line(card, label, 12, Font.BOLD, DesktopStyle.MUTED);
        JTextArea text = new JTextArea(value);
        text.setFont(DesktopStyle.font(14, Font.PLAIN));
        text.setForeground(DesktopStyle.INK);
        text.setEditable(false);
        text.setOpaque(false);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setSize(232, Short.MAX_VALUE);
        text.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.min(text.getPreferredSize().height + 3, 73)));
        text.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(text);
    }

    private void line(JPanel card, String value, int size, int weight, Color color) {
        JLabel label = DesktopStyle.label(value, size, weight, color);
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(label);
    }

    private void addAction(JPanel panel, String title, boolean primary, Runnable work) {
        JButton button = action(title, primary, work);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        panel.add(button);
        panel.add(Box.createVerticalStrut(5));
    }

    private JButton action(String title, boolean primary, Runnable work) {
        JButton button = DesktopStyle.button(title, primary);
        button.addActionListener(event -> work.run());
        return button;
    }

    private JMenuItem menuItem(String title, Runnable work) {
        JMenuItem item = new JMenuItem(title);
        item.addActionListener(event -> work.run());
        return item;
    }

    private void edit(Long id) {
        RecordEditor.open(window, data, Relation.ORDERS, id, saved -> {
            if (id == null) {
                search.setText("");
                if (filter.getSelectedItem() != OrderFilter.ALL) {
                    filter.setSelectedItem(OrderFilter.ALL);
                    return;
                }
            }
            load(id == null ? 0 : page, saved);
        });
    }

    private void open(OrderSummary order) {
        window.run("Загрузка карточки…", () -> new OrderDetails(data.getRecord(Relation.DETAILS, order.id()),
                orders.getParticipants(order.id())), detail -> {
            JPanel card = Dialogs.form();
            int row = 0;
            String[] keys = {"client_name", "client_email", "project_lead", "notary", "translation_type",
                    "original_language", "target_languages", "input_format", "output_format", "words_count",
                    "request_date", "planned_end_date", "real_end_date", "price", "notes"};
            Dialogs.field(card, row++, "Статус", status(order.status()));
            for (String key : keys) {
                Object value = detail.values().get(key);
                if (value != null) {
                    JTextArea text = new JTextArea("price".equals(key)
                            ? DesktopStyle.money((Number) value) : RecordEditor.display(value), 1, 30);
                    text.setEditable(false);
                    text.setOpaque(false);
                    text.setLineWrap(true);
                    text.setWrapStyleWord(true);
                    text.setSize(350, Short.MAX_VALUE);
                    Dialogs.field(card, row++, RecordEditor.label(key), text);
                }
            }
            String names = detail.participants().stream().map(RecordOption::label)
                    .collect(java.util.stream.Collectors.joining(", "));
            JTextArea participants = new JTextArea(names.isEmpty() ? "Не назначены" : names, 2, 28);
            participants.setEditable(false);
            participants.setOpaque(false);
            participants.setLineWrap(true);
            participants.setWrapStyleWord(true);
            Dialogs.field(card, row, "Переводчики", participants);
            JScrollPane scroll = DesktopStyle.scroll(card);
            scroll.setPreferredSize(new Dimension(590, Math.min(card.getPreferredSize().height + 8, 520)));
            JOptionPane.showMessageDialog(window, scroll, "Заказ № " + order.id(), JOptionPane.PLAIN_MESSAGE);
        });
    }

    private void assign(OrderSummary order) {
        window.run("Загрузка переводчиков…", () -> {
            List<Long> assigned = orders.getParticipants(order.id()).stream().map(RecordOption::id).toList();
            return data.getOptions(Relation.TRANSLATORS).stream().filter(option -> !assigned.contains(option.id()))
                    .toList();
        }, options -> {
            if (options.isEmpty()) {
                window.notice("Все переводчики уже назначены на этот заказ.");
                return;
            }
            JPanel form = Dialogs.form();
            JPanel choices = new JPanel();
            choices.setLayout(new BoxLayout(choices, BoxLayout.Y_AXIS));
            List<JCheckBox> boxes = options.stream().map(option -> new JCheckBox(option.label())).toList();
            boxes.forEach(choices::add);
            JScrollPane scroll = DesktopStyle.scroll(choices);
            scroll.setPreferredSize(new Dimension(320, Math.min(230, Math.max(80, choices.getPreferredSize().height + 12))));
            Dialogs.field(form, 0, "Переводчики", scroll);
            if (confirm(form, "Назначить переводчиков · заказ № " + order.id(), "Назначить")) {
                List<Long> ids = java.util.stream.IntStream.range(0, options.size())
                        .filter(i -> boxes.get(i).isSelected()).mapToObj(i -> options.get(i).id()).toList();
                if (ids.isEmpty()) {
                    window.notice("Выберите хотя бы одного переводчика.");
                } else {
                    change(order, "Назначение переводчиков…", () -> {
                        if (ids.size() == 1) {
                            orders.addTranslator(order.id(), ids.getFirst());
                        } else {
                            orders.assignTranslators(order.id(), ids);
                        }
                    });
                }
            }
        });
    }

    private void addLanguage(OrderSummary order) {
        window.run("Загрузка языков…", () -> {
            long original = ((Number) data.getRecord(Relation.ORDERS, order.id()).get("original_language_id")).longValue();
            List<Long> targets = orders.getTargetLanguageIds(order.id());
            return data.getOptions(Relation.LANGUAGES).stream()
                    .filter(option -> option.id() != original && !targets.contains(option.id())).toList();
        }, options ->
                choose("Добавить язык · заказ № " + order.id(), "Язык перевода", options,
                        option -> change(order, "Добавление языка…", () -> orders.addLanguage(order.id(), option.id()))));
    }

    private void transfer(OrderSummary order) {
        window.run("Загрузка переводчиков…", () -> new TransferOptions(orders.getParticipants(order.id()),
                data.getOptions(Relation.TRANSLATORS)), options -> {
            if (options.current().isEmpty()) {
                window.notice("Сначала назначьте переводчика на этот заказ.");
                return;
            }
            List<Long> current = options.current().stream().map(RecordOption::id).toList();
            List<RecordOption> replacements = options.all().stream().filter(option -> !current.contains(option.id())).toList();
            if (replacements.isEmpty()) {
                window.notice("Нет свободного переводчика для замены.");
                return;
            }
            JComboBox<RecordOption> from = choices(options.current());
            JComboBox<RecordOption> to = choices(replacements);
            JPanel form = Dialogs.form();
            Dialogs.field(form, 0, "Текущий переводчик", from);
            Dialogs.field(form, 1, "Новый переводчик", to);
            if (confirm(form, "Передать заказ № " + order.id(), "Передать")) {
                RecordOption original = (RecordOption) from.getSelectedItem();
                RecordOption replacement = (RecordOption) to.getSelectedItem();
                change(order, "Передача заказа…", () -> orders.transfer(order.id(), original.id(), replacement.id()));
            }
        });
    }

    private void choose(String title, String field, List<RecordOption> options, Consumer<RecordOption> callback) {
        if (options.isEmpty()) {
            window.notice("Все доступные языки уже указаны для этого заказа.");
            return;
        }
        JComboBox<RecordOption> choices = choices(options);
        JPanel form = Dialogs.form();
        Dialogs.field(form, 0, field, choices);
        if (confirm(form, title, "Добавить")) {
            callback.accept((RecordOption) choices.getSelectedItem());
        }
    }

    private JComboBox<RecordOption> choices(List<RecordOption> options) {
        JComboBox<RecordOption> box = new JComboBox<>(options.toArray(RecordOption[]::new));
        box.setPrototypeDisplayValue(new RecordOption(null, "Выберите запись из справочника"));
        return box;
    }

    private boolean confirm(Object content, String title, String action) {
        return JOptionPane.showOptionDialog(window, content, title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new String[]{action, "Отмена"}, "Отмена") == 0;
    }

    private void complete(OrderSummary order) {
        if (confirm("Завершить заказ № " + order.id() + " и зафиксировать фактическое время?",
                "Завершение заказа", "Завершить")) {
            change(order, "Завершение заказа…", () -> orders.complete(order.id()));
        }
    }

    private void delete(OrderSummary order) {
        if (confirm("Удалить заказ № " + order.id() + ", его языки и назначения переводчиков?",
                "Удаление заказа", "Удалить")) {
            change(order, "Удаление заказа…", () -> data.delete(Relation.ORDERS, order.id()));
        }
    }

    private void change(OrderSummary order, String message, Runnable operation) {
        window.run(message, () -> {
            operation.run();
            return order.id();
        }, id -> load(page, id));
    }

    private static String client(OrderSummary order) {
        return order.client() == null || order.client().isBlank() ? "Заказчик не указан" : order.client();
    }

    private static String route(OrderSummary order) {
        return order.originalLanguage() + " → " + (order.targetLanguages() == null ? "не выбраны" : order.targetLanguages());
    }

    private record TransferOptions(List<RecordOption> current, List<RecordOption> all) {
    }

    private record OrderDetails(java.util.Map<String, Object> values, List<RecordOption> participants) {
    }
}
