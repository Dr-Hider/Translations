package com.example.translations.desktop;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.util.Arrays;

final class Dialogs {
    private Dialogs() {
    }

    static JPanel form() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        return panel;
    }

    static JLabel field(JPanel form, int row, String label, JComponent component) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridy = row;
        constraints.anchor = GridBagConstraints.NORTHWEST;
        constraints.insets = new Insets(4, 5, 4, 10);
        JLabel fieldLabel = new JLabel(label);
        form.add(fieldLabel, constraints);

        constraints.gridx = 1;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        form.add(component, constraints);
        return fieldLabel;
    }

    static void showText(Component parent, String title, String text) {
        JTextArea area = new JTextArea(text, 18, 74);
        area.setEditable(false);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setCaretPosition(0);
        JOptionPane.showMessageDialog(parent, new JScrollPane(area), title, JOptionPane.PLAIN_MESSAGE);
    }

    static void showError(Component parent, Throwable exception) {
        showError(parent, exception, "Не удалось выполнить действие. Попробуйте снова.");
    }

    static void showError(Component parent, Throwable exception, String fallback) {
        showNotice(parent, "Не удалось выполнить действие", ErrorMessages.message(exception, fallback),
                "OptionPane.errorIcon");
    }

    static void showWarning(Component parent, String title, String message) {
        showNotice(parent, title, message, "OptionPane.warningIcon");
    }

    private static void showNotice(Component parent, String title, String message, String iconKey) {
        Window owner = parent instanceof Window window ? window : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, title, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        dialog.setResizable(false);

        GraphicsConfiguration screen = dialog.getGraphicsConfiguration();
        Rectangle usable = new Rectangle(screen.getBounds());
        Insets screenInsets = Toolkit.getDefaultToolkit().getScreenInsets(screen);
        usable.x += screenInsets.left;
        usable.y += screenInsets.top;
        usable.width -= screenInsets.left + screenInsets.right;
        usable.height -= screenInsets.top + screenInsets.bottom;

        JPanel content = new JPanel(new BorderLayout(0, 16));
        content.setBorder(BorderFactory.createEmptyBorder(16, 18, 14, 18));
        JPanel body = new JPanel(new BorderLayout(12, 0));
        JLabel icon = new JLabel(UIManager.getIcon(iconKey));
        icon.setVerticalAlignment(SwingConstants.TOP);
        body.add(icon, BorderLayout.WEST);

        JTextArea text = new JTextArea(message);
        text.setFont(UIManager.getFont("Label.font"));
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setEditable(false);
        text.setOpaque(false);
        text.setBorder(BorderFactory.createEmptyBorder(2, 0, 2, 0));

        JScrollPane scroll = new JScrollPane(text, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setViewportBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        int messageWidth = Math.min(460, usable.width - 100 - icon.getPreferredSize().width);
        int maxHeight = Math.min(360, usable.height / 2);
        text.setSize(messageWidth, Short.MAX_VALUE);
        int messageHeight = text.getPreferredSize().height;
        if (messageHeight > maxHeight) {
            messageWidth += scroll.getVerticalScrollBar().getPreferredSize().width;
        }
        scroll.setPreferredSize(new Dimension(messageWidth, Math.min(messageHeight, maxHeight)));
        text.setCaretPosition(0);
        body.add(scroll, BorderLayout.CENTER);
        content.add(body, BorderLayout.CENTER);

        JButton close = DesktopStyle.button("ОК", true);
        close.addActionListener(event -> dialog.dispose());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        actions.add(close);
        content.add(actions, BorderLayout.SOUTH);
        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(close);
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        Point location = dialog.getLocation();
        dialog.setLocation(
                Math.clamp(location.x, usable.x, usable.x + Math.max(0, usable.width - dialog.getWidth())),
                Math.clamp(location.y, usable.y, usable.y + Math.max(0, usable.height - dialog.getHeight())));
        dialog.setVisible(true);
    }

    static char[] newPassword(Component parent, String rules) {
        JPasswordField password = new JPasswordField(22);
        JPasswordField repeat = new JPasswordField(22);
        JPanel form = form();
        field(form, 0, "Новый пароль", password);
        field(form, 1, "Повторите пароль", repeat);
        JLabel hint = new JLabel("<html><body style='width:330px'>" + rules + "</body></html>");
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.add(hint, BorderLayout.NORTH);
        content.add(form, BorderLayout.CENTER);

        if (JOptionPane.showConfirmDialog(parent, content, "Смена пароля", JOptionPane.OK_CANCEL_OPTION)
                != JOptionPane.OK_OPTION) {
            return null;
        }

        char[] first = password.getPassword();
        char[] second = repeat.getPassword();
        boolean equal = Arrays.equals(first, second);
        Arrays.fill(second, '\0');
        password.setText("");
        repeat.setText("");
        if (!equal) {
            Arrays.fill(first, '\0');
            showWarning(parent, "Смена пароля", "Пароли не совпадают. Введите новый пароль дважды.");
            return null;
        }
        return first;
    }
}
