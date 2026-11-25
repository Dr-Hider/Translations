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
import java.util.Optional;

final class UsersPanel extends JPanel {
    private final DesktopWindow window;
    private final UserService service;
    private final JTable table = new JTable();
    private final JButton edit = DesktopStyle.button("Редактировать", false);
    private final JButton remove = DesktopStyle.button("Удалить", false);
    private List<UserResponse> users = List.of();

    UsersPanel(DesktopWindow window, UserService service) {
        super(new BorderLayout(0, 10));
        this.window = window;
        this.service = service;
        setBorder(BorderFactory.createEmptyBorder(12, 10, 10, 10));
        JButton create = DesktopStyle.button("Создать пользователя", true);
        create.addActionListener(event -> showEditor(null));
        edit.addActionListener(event -> selectedUser().ifPresent(this::showEditor));
        remove.addActionListener(event -> selectedUser().ifPresent(this::delete));
        JButton refresh = DesktopStyle.button("Обновить", false);
        refresh.addActionListener(event -> reload());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        actions.add(create);
        actions.add(edit);
        actions.add(remove);
        actions.add(refresh);
        add(actions, BorderLayout.NORTH);
        DesktopStyle.table(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> updateActions());
        table.setDefaultRenderer(Object.class, DesktopStyle.cells());
        add(DesktopStyle.scroll(table), BorderLayout.CENTER);
        render(List.of());
    }

    void reload() {
        window.run("Загрузка пользователей…", service::getAll, this::render);
    }

    private void render(List<UserResponse> users) {
        this.users = users;
        var model = new DefaultTableModel(new String[]{"Логин", "Роль"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        users.forEach(user -> model.addRow(new Object[]{user.username(), user.profile()}));
        table.setModel(model);
        updateActions();
    }

    private Optional<UserResponse> selectedUser() {
        int row = table.getSelectedRow();
        return row < 0 || row >= users.size() ? Optional.empty()
                : Optional.of(users.get(table.convertRowIndexToModel(row)));
    }

    private void updateActions() {
        boolean allowed = selectedUser().map(user -> service.canManage(user.username())).orElse(false);
        edit.setEnabled(allowed);
        remove.setEnabled(allowed);
        String hint = !allowed && selectedUser().isPresent()
                ? "Пароль этой записи можно изменить через «Мой профиль»." : null;
        edit.setToolTipText(hint);
        remove.setToolTipText(hint);
    }

    private void showEditor(UserResponse user) {
        boolean creating = user == null;
        JTextField login = new JTextField(creating ? "" : user.username(), 25);
        JComboBox<UserProfile> role = new JComboBox<>(UserProfile.values());
        role.setSelectedItem(creating ? UserProfile.EMPLOYEE : user.profile());
        JPasswordField password = new JPasswordField(25);
        JPasswordField repeat = new JPasswordField(25);
        JPanel form = Dialogs.form();
        Dialogs.field(form, 0, "Логин", login);
        Dialogs.field(form, 1, "Роль", role);
        Dialogs.field(form, 2, creating ? "Пароль" : "Новый пароль", password);
        Dialogs.field(form, 3, "Повторите пароль", repeat);
        String passwordHint = creating ? PasswordPolicy.RULES
                : "Чтобы сохранить текущий пароль, оставьте оба поля пустыми. " + PasswordPolicy.RULES;
        JTextArea hint = new JTextArea(passwordHint, creating ? 3 : 4, 36);
        hint.setEditable(false);
        hint.setOpaque(false);
        hint.setLineWrap(true);
        hint.setWrapStyleWord(true);
        Dialogs.field(form, 4, "", hint);
        String title = creating ? "Новый пользователь" : "Редактирование пользователя";
        String action = creating ? "Создать" : "Сохранить";
        while (JOptionPane.showOptionDialog(window, form, title, JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, new String[]{action, "Отмена"}, action) == 0) {
            char[] secret = password.getPassword();
            char[] repeated = repeat.getPassword();
            password.setText("");
            repeat.setText("");
            boolean matches = Arrays.equals(secret, repeated);
            Arrays.fill(repeated, '\0');
            if (!matches) {
                Arrays.fill(secret, '\0');
                JOptionPane.showMessageDialog(window, "Пароли не совпадают. Введите их заново.");
                continue;
            }
            String username = login.getText();
            UserProfile profile = (UserProfile) role.getSelectedItem();
            window.run(creating ? "Создание пользователя…" : "Сохранение изменений…", () -> {
                try {
                    if (creating) {
                        service.create(username, profile, secret);
                    } else {
                        service.update(user.username(), username, profile, secret);
                    }
                    return service.getAll();
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, users -> {
                render(users);
                window.notice(creating ? "Пользователь создан." : "Изменения сохранены.");
            });
            break;
        }
        password.setText("");
        repeat.setText("");
    }

    private void delete(UserResponse user) {
        int result = JOptionPane.showOptionDialog(window,
                "Удалить пользователя «" + user.username() + "»? Он потеряет доступ к программе.",
                "Удаление пользователя", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
                new String[]{"Удалить", "Отмена"}, "Отмена");
        if (result == 0) {
            window.run("Удаление пользователя…", () -> {
                service.delete(user.username());
                return service.getAll();
            }, users -> {
                render(users);
                window.notice("Пользователь удалён.");
            });
        }
    }
}
