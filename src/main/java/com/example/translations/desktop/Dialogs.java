package com.example.translations.desktop;

import org.postgresql.util.PSQLException;

import javax.swing.*;
import java.awt.*;
import java.sql.SQLException;
import java.util.Arrays;

final class Dialogs {
    private Dialogs() {
    }

    static JPanel form() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        return panel;
    }

    static void field(JPanel form, int row, String label, JComponent component) {
        GridBagConstraints constraints = new GridBagConstraints();
        constraints.gridy = row;
        constraints.anchor = GridBagConstraints.NORTHWEST;
        constraints.insets = new Insets(4, 5, 4, 10);
        form.add(new JLabel(label), constraints);

        constraints.gridx = 1;
        constraints.weightx = 1;
        constraints.fill = GridBagConstraints.HORIZONTAL;
        form.add(component, constraints);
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
        Throwable cause = exception;
        while (cause.getCause() != null && !(cause instanceof PSQLException)) {
            cause = cause.getCause();
        }

        String message = cause.getMessage();
        if (cause instanceof PSQLException postgres && postgres.getServerErrorMessage() != null) {
            var error = postgres.getServerErrorMessage();
            message = error.getMessage();
            if (error.getDetail() != null) {
                message += "\n" + error.getDetail();
            }
        }
        if (cause instanceof SQLException sql && "28P01".equals(sql.getSQLState())) {
            message = "Неверное имя пользователя или пароль.";
        }
        showText(parent, "Операция не выполнена", message == null ? cause.toString() : message);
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
            showError(parent, new IllegalArgumentException("Введённые пароли различаются."));
            return null;
        }
        return first;
    }
}
