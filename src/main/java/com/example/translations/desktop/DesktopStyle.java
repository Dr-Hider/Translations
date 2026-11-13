package com.example.translations.desktop;

import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class DesktopStyle {
    static final Color BACKGROUND = new Color(0xF4F6FA);
    static final Color WHITE = Color.WHITE;
    static final Color INK = new Color(0x17243B);
    static final Color MUTED = new Color(0x52627A);
    static final Color LINE = new Color(0xDDE4ED);
    static final Color NAVY = new Color(0x14233C);
    static final Color BLUE = new Color(0x2555CB);
    static final Color BLUE_LIGHT = new Color(0xE9F0FF);
    static final Color GREEN = new Color(0x147151);
    static final Color RED = new Color(0xA5363C);
    static final Color AMBER = new Color(0x8B570B);
    private static final Locale RUSSIAN = Locale.forLanguageTag("ru-RU");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", RUSSIAN);
    private static final DateTimeFormatter SHORT_DATE = DateTimeFormatter.ofPattern("dd.MM.yy HH:mm", RUSSIAN);

    private DesktopStyle() {
    }

    static void install() {
        Font regular = font(14, Font.PLAIN);
        for (String key : new String[]{"Label.font", "Button.font", "ComboBox.font", "TextField.font",
                "PasswordField.font", "TextArea.font", "Table.font", "TableHeader.font", "TabbedPane.font",
                "CheckBox.font", "List.font", "OptionPane.messageFont"}) {
            UIManager.put(key, regular);
        }
        UIManager.put("Panel.background", BACKGROUND);
        UIManager.put("Label.foreground", INK);
        UIManager.put("Table.background", WHITE);
        UIManager.put("Table.foreground", INK);
        UIManager.put("Table.selectionBackground", BLUE_LIGHT);
        UIManager.put("Table.selectionForeground", INK);
        UIManager.put("TabbedPane.contentAreaColor", WHITE);
        UIManager.put("OptionPane.background", BACKGROUND);
        UIManager.put("OptionPane.okButtonText", "ОК");
        UIManager.put("OptionPane.cancelButtonText", "Отмена");
        UIManager.put("OptionPane.yesButtonText", "Да");
        UIManager.put("OptionPane.noButtonText", "Нет");
    }

    static Font font(int size, int weight) {
        return new Font("Segoe UI", weight, size);
    }

    static JLabel label(String value, int size, int weight, Color color) {
        JLabel label = new JLabel(value);
        label.setFont(font(size, weight));
        label.setForeground(color);
        return label;
    }

    static JButton button(String label, boolean primary) {
        JButton button = new JButton(label) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D paint = (Graphics2D) graphics.create();
                paint.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                Color background = primary ? BLUE : WHITE;
                if (!isEnabled()) {
                    background = new Color(0xEDF0F5);
                } else if (getModel().isPressed()) {
                    background = primary ? new Color(0x1C409C) : new Color(0xDCE7F8);
                } else if (getModel().isRollover()) {
                    background = primary ? new Color(0x2049B2) : BLUE_LIGHT;
                }
                paint.setColor(background);
                paint.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                paint.setColor(hasFocus() ? BLUE : primary && isEnabled() ? background : LINE);
                paint.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 10, 10);
                paint.dispose();
                super.paintComponent(graphics);
            }
        };
        button.setContentAreaFilled(false);
        button.setFocusPainted(false);
        button.setForeground(primary ? WHITE : INK);
        button.setFont(font(13, Font.BOLD));
        button.setBorder(BorderFactory.createEmptyBorder(9, 13, 9, 13));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return button;
    }

    static JPanel surface(LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(WHITE);
        panel.setBorder(BorderFactory.createLineBorder(LINE));
        return panel;
    }

    static void table(JTable table) {
        table.setRowHeight(42);
        table.setFillsViewportHeight(true);
        table.setShowVerticalLines(false);
        table.setGridColor(new Color(0xECF0F5));
        table.setIntercellSpacing(new Dimension(0, 1));
        table.getTableHeader().setReorderingAllowed(false);
        table.getTableHeader().setDefaultRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                           boolean focus, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focus, row, column);
                setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 8));
                setFont(font(12, Font.BOLD));
                setForeground(MUTED);
                setBackground(new Color(0xF8FAFD));
                return this;
            }
        });
    }

    static DefaultTableCellRenderer cells() {
        return new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                           boolean focus, int row, int column) {
                super.getTableCellRendererComponent(table, value, selected, focus, row, column);
                setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 8));
                setText(value == null ? "—" : RecordEditor.display(value));
                return this;
            }
        };
    }

    static JScrollPane scroll(JComponent content) {
        JScrollPane scroll = new JScrollPane(content);
        scroll.getViewport().setBackground(WHITE);
        scroll.setBorder(BorderFactory.createLineBorder(LINE));
        return scroll;
    }

    static String date(LocalDateTime value) {
        return value == null ? "—" : DATE.format(value);
    }

    static String shortDate(LocalDateTime value) {
        return value == null ? "—" : SHORT_DATE.format(value);
    }

    static String duration(Duration value) {
        if (value == null) {
            return "—";
        }
        if (value.toDays() > 0) {
            return value.toDays() + " д " + value.toHoursPart() + " ч";
        }
        if (value.toHours() > 0) {
            return value.toHours() + " ч " + value.toMinutesPart() + " мин";
        }
        return value.toMinutes() > 0 ? value.toMinutes() + " мин" : "Меньше минуты";
    }

    static String money(Number value) {
        NumberFormat format = NumberFormat.getNumberInstance(RUSSIAN);
        format.setMinimumFractionDigits(0);
        format.setMaximumFractionDigits(2);
        return format.format(value) + " ₽";
    }
}
