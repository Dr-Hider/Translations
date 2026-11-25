package com.example.translations.desktop;

import com.example.translations.api.security.PasswordPolicy;
import com.example.translations.api.security.UserProfile;
import com.example.translations.api.user.dto.UserResponse;
import com.example.translations.api.user.service.UserService;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.Arrays;
import java.util.List;

final class UsersPanel extends JPanel {
    private final DesktopWindow window;
    private final UserService service;
    private final JTable table = new JTable();

    UsersPanel(DesktopWindow window, UserService service) {
        super(new BorderLayout(0, 10));
        this.window = window;
        this.service = service;
        setBorder(BorderFactory.createEmptyBorder(12, 10, 10, 10));
        JButton create = DesktopStyle.button("Создать пользователя", true);
        create.addActionListener(event -> create());
        JButton refresh = DesktopStyle.button("Обновить", false);
        refresh.addActionListener(event -> reload());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.add(create);
        actions.add(refresh);
        add(actions, BorderLayout.NORTH);
        DesktopStyle.table(table);
        table.setDefaultRenderer(Object.class, DesktopStyle.cells());
        add(DesktopStyle.scroll(table), BorderLayout.CENTER);
        render(List.of());
    }

    void reload() {
        window.run("Загрузка пользователей…", service::getAll, this::render);
    }

    private void render(List<UserResponse> users) {
        var model = new DefaultTableModel(new String[]{"Логин", "Роль"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        users.forEach(user -> model.addRow(new Object[]{user.username(), user.profile()}));
        table.setModel(model);
    }

    private void create() {
        JTextField login = new JTextField(25);
        JComboBox<UserProfile> role = new JComboBox<>(UserProfile.values());
        role.setSelectedItem(UserProfile.EMPLOYEE);
        JPasswordField password = new JPasswordField(25);
        JPasswordField repeat = new JPasswordField(25);
        JPanel form = Dialogs.form();
        Dialogs.field(form, 0, "Логин", login);
        Dialogs.field(form, 1, "Роль", role);
        Dialogs.field(form, 2, "Пароль", password);
        Dialogs.field(form, 3, "Повторите пароль", repeat);
        JTextArea hint = new JTextArea(PasswordPolicy.RULES, 3, 36);
        hint.setEditable(false);
        hint.setOpaque(false);
        hint.setLineWrap(true);
        hint.setWrapStyleWord(true);
        Dialogs.field(form, 4, "", hint);
        if (JOptionPane.showOptionDialog(window, form, "Новый пользователь", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new String[]{"Создать", "Отмена"}, "Создать") == 0) {
            char[] secret = password.getPassword();
            char[] repeated = repeat.getPassword();
            password.setText("");
            repeat.setText("");
            boolean matches = Arrays.equals(secret, repeated);
            Arrays.fill(repeated, '\0');
            if (!matches) {
                Arrays.fill(secret, '\0');
                JOptionPane.showMessageDialog(window, "Пароли не совпадают. Введите их заново.");
                return;
            }
            String username = login.getText();
            UserProfile profile = (UserProfile) role.getSelectedItem();
            window.run("Создание пользователя…", () -> {
                try {
                    service.create(username, profile, secret);
                    return service.getAll();
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, users -> {
                render(users);
                window.notice("Пользователь создан.");
            });
        }
        password.setText("");
        repeat.setText("");
    }
}
