package com.example.translations.desktop;

import com.example.translations.api.admin.dto.Replica;
import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.admin.service.ReplicaService;
import com.example.translations.api.exception.UserMessageException;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.Arrays;
import java.util.List;

final class ReplicaPanel extends JPanel {
    private final DesktopWindow window;
    private final AdminService admin;
    private final ReplicaService service;
    private final JTable table = new JTable();
    private final JButton edit = DesktopStyle.button("Изменить", false);
    private final JButton check = DesktopStyle.button("Проверить связь", false);
    private final JButton delete = DesktopStyle.button("Отключить", false);
    private List<Replica> replicas = List.of();

    ReplicaPanel(DesktopWindow window, AdminService admin, ReplicaService service) {
        super(new BorderLayout(0, 8));
        this.window = window;
        this.admin = admin;
        this.service = service;
        setBorder(BorderFactory.createEmptyBorder(12, 10, 10, 10));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        controls.add(button("+ Подключить реплику", true, () -> configure(null)));
        controls.add(edit);
        controls.add(check);
        controls.add(delete);
        controls.add(button("Обновить список", false, this::reload));
        controls.add(button("Состояние основного сервера", false, () ->
                window.run("Проверка обмена данными…", admin::replicationStatus,
                        status -> Dialogs.showText(window, "Обмен данными", status))));
        add(controls, BorderLayout.NORTH);
        DesktopStyle.table(table);
        table.setDefaultRenderer(Object.class, DesktopStyle.cells());
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getSelectionModel().addListSelectionListener(event -> updateButtons());
        add(DesktopStyle.scroll(table), BorderLayout.CENTER);
        edit.addActionListener(event -> configure(selected()));
        check.addActionListener(event -> check(selected()));
        delete.addActionListener(event -> disconnect(selected()));
        render(List.of());
    }

    void reload() {
        reload(null);
    }

    private void reload(String message) {
        window.run("Загрузка списка реплик…", "Не удалось открыть список. Проверьте, настроен ли обмен данными.",
                service::list, items -> {
                    render(items);
                    if (message != null) {
                        window.notice(message);
                    }
                });
    }

    private void render(List<Replica> items) {
        replicas = items;
        var model = new DefaultTableModel(new String[]{"Название", "Адрес", "База назначения", "Пользователь"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
        for (Replica item : items) {
            model.addRow(new Object[]{item.name(), item.address(), item.database(), item.username()});
        }
        table.setModel(model);
        updateButtons();
    }

    private void updateButtons() {
        boolean selected = selected() != null;
        edit.setEnabled(selected);
        check.setEnabled(selected);
        delete.setEnabled(selected);
    }

    private Replica selected() {
        int row = table.getSelectedRow();
        return row >= 0 && row < replicas.size() ? replicas.get(row) : null;
    }

    private void configure(Replica current) {
        boolean create = current == null;
        JTextField name = new JTextField(create ? "" : current.name(), 24);
        JTextField address = new JTextField(create ? "" : current.address(), 24);
        JTextField database = new JTextField(create ? "translations_db" : current.database(), 24);
        JTextField username = new JTextField(create ? "" : current.username(), 24);
        JPasswordField password = new JPasswordField(24);
        JTextField source = new JTextField(create ? service.sourceAddress() : "", 24);
        JPasswordField sourcePassword = new JPasswordField(24);
        JPanel fields = Dialogs.form();
        Dialogs.field(fields, 0, "Название реплики", name);
        Dialogs.field(fields, 1, "Адрес назначения", address);
        Dialogs.field(fields, 2, "База назначения", database);
        Dialogs.field(fields, 3, "Пользователь", username);
        Dialogs.field(fields, 4, "Пароль пользователя", password);
        Dialogs.field(fields, 5, create ? "Адрес основной базы для реплики" : "Новый адрес основной базы", source);
        Dialogs.field(fields, 6, create ? "Пароль передачи данных" : "Новый пароль передачи данных", sourcePassword);
        JPanel form = new JPanel(new BorderLayout(0, 8));
        form.add(fields, BorderLayout.CENTER);
        if (create) {
            form.add(new JLabel("На отдельном сервере выберите пустую базу для копии."), BorderLayout.NORTH);
        } else {
            form.add(new JLabel("Поля основной базы заполните, если нужно обновить подключение для передачи данных."),
                    BorderLayout.NORTH);
        }
        String title = create ? "Подключить реплику" : "Изменить параметры доступа";
        while (JOptionPane.showConfirmDialog(window, form, title, JOptionPane.OK_CANCEL_OPTION)
                == JOptionPane.OK_OPTION) {
            try {
                Replica next = service.settings(name.getText(), address.getText(), database.getText(), username.getText());
                char[] remoteSecret = password.getPassword();
                char[] sourceSecret = sourcePassword.getPassword();
                String sourceAddress = source.getText();
                password.setText("");
                sourcePassword.setText("");
                window.run(create ? "Подключение реплики…" : "Проверка новых параметров…", () -> {
                    try {
                        if (create) {
                            service.create(next, sourceAddress, sourceSecret, remoteSecret);
                        } else {
                            service.update(current, next, remoteSecret, sourceAddress, sourceSecret);
                        }
                    } finally {
                        Arrays.fill(remoteSecret, '\0');
                        Arrays.fill(sourceSecret, '\0');
                    }
                    return null;
                }, ignored -> reload(create ? "Реплика подключена. Началось копирование данных."
                        : "Параметры подключения обновлены."));
                return;
            } catch (UserMessageException exception) {
                Dialogs.showError(window, exception);
            }
        }
        password.setText("");
        sourcePassword.setText("");
    }

    private void check(Replica replica) {
        char[] password = password(replica, "Проверить связь");
        if (password != null) {
            window.run("Проверка связи с репликой…", () -> {
                try {
                    return service.status(replica, password);
                } finally {
                    Arrays.fill(password, '\0');
                }
            }, result -> Dialogs.showText(window, replica.name(), result));
        }
    }

    private void disconnect(Replica replica) {
        char[] password = password(replica, "Отключить реплику");
        if (password != null) {
            window.run("Отключение реплики…", () -> {
                try {
                    service.delete(replica, password);
                    return null;
                } finally {
                    Arrays.fill(password, '\0');
                }
            }, ignored -> reload("Реплика отключена. Уже скопированные данные сохранены."));
        }
    }

    private char[] password(Replica replica, String title) {
        JPanel form = Dialogs.form();
        JPasswordField password = new JPasswordField(24);
        Dialogs.field(form, 0, "Реплика", new JLabel(replica.name()));
        Dialogs.field(form, 1, "Пароль для " + replica.username(), password);
        int result = JOptionPane.showConfirmDialog(window, form, title, JOptionPane.OK_CANCEL_OPTION);
        char[] value = result == JOptionPane.OK_OPTION ? password.getPassword() : null;
        password.setText("");
        return value;
    }

    private JButton button(String text, boolean primary, Runnable work) {
        JButton button = DesktopStyle.button(text, primary);
        button.addActionListener(event -> work.run());
        return button;
    }
}
