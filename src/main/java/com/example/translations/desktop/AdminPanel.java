package com.example.translations.desktop;

import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;

final class AdminPanel extends JPanel {
    private final DesktopWindow window;
    private final AdminService service;
    private final JTabbedPane tools = new JTabbedPane();
    private final RelationPanel audit;

    AdminPanel(DesktopWindow window, AdminService service, DataService dataService) {
        super(new BorderLayout());
        this.window = window;
        this.service = service;

        audit = new RelationPanel(window, dataService, false, Relation.DML, Relation.DDL);
        JPanel logs = new JPanel(new BorderLayout());
        logs.add(actions("Аудит DML заполняется при изменении данных. Для аудита DDL создайте тестовый объект.",
                button("Демонстрация DDL", () -> window.run("Проверка аудита DDL…", () -> {
                    service.demonstrateDdl();
                    return null;
                }, result -> audit.showRelation(Relation.DDL)))), BorderLayout.NORTH);
        logs.add(audit, BorderLayout.CENTER);

        tools.addTab("Аудит", logs);
        tools.addTab("Резервные копии", actions("Восстановление создаёт отдельную тестовую базу.",
                button("Создать копию", this::backup), button("Восстановить из копии", this::restore)));
        tools.addTab("Репликация", actions("Состояние публикаций, подписок и подключений текущей базы.",
                button("Проверить состояние", () -> window.run("Проверка репликации…", service::replicationStatus,
                        status -> Dialogs.showText(window, "Репликация PostgreSQL", status)))));
        tools.addTab("Планировщик", actions("Управление еженедельной задачей резервного копирования в Windows.",
                button("Показать задачу", () -> window.run("Запрос к Планировщику…", service::schedulerStatus,
                        status -> Dialogs.showText(window, "Задача резервного копирования", status))),
                button("Запустить задачу", () -> window.run("Запуск задачи…", () -> {
                    service.runScheduledBackup();
                    return null;
                }, result -> window.notice("Планировщик принял запрос на запуск."))),
                button("Открыть Планировщик Windows", () -> window.run("Запуск Планировщика…", () -> {
                    service.openScheduler();
                    return null;
                }, result -> window.notice("Планировщик запущен.")))));
        tools.addChangeListener(event -> refreshAudit());
        add(tools, BorderLayout.CENTER);
    }

    void refreshAudit() {
        if (tools.getSelectedIndex() == 0) {
            audit.reload();
        }
    }

    private void backup() {
        JFileChooser picker = picker();
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        picker.setSelectedFile(new java.io.File("translations_" + timestamp + ".dump"));
        if (picker.showSaveDialog(window) == JFileChooser.APPROVE_OPTION) {
            Path path = picker.getSelectedFile().toPath();
            window.run("Резервное копирование…", () -> {
                service.backup(path);
                return path.toAbsolutePath();
            }, saved -> Dialogs.showText(window, "Копия создана", saved.toString()));
        }
    }

    private void restore() {
        JFileChooser picker = picker();
        if (picker.showOpenDialog(window) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path path = picker.getSelectedFile().toPath();
        JTextField owner = new JTextField("postgres", 18);
        JPasswordField password = new JPasswordField(18);
        JPanel form = Dialogs.form();
        Dialogs.field(form, 0, "Роль PostgreSQL с правами восстановления", owner);
        Dialogs.field(form, 1, "Пароль", password);
        if (JOptionPane.showConfirmDialog(window, form, "Восстановление в отдельную базу",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            String username = owner.getText().strip();
            char[] secret = password.getPassword();
            password.setText("");
            window.run("Восстановление копии…", () -> {
                try {
                    return service.restore(path, username, secret);
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, database -> Dialogs.showText(window, "Восстановление завершено", "Тестовая база " + database));
        }
    }

    private JFileChooser picker() {
        JFileChooser picker = new JFileChooser();
        picker.setFileFilter(new FileNameExtensionFilter("Архив PostgreSQL (*.dump)", "dump"));
        return picker;
    }

    private JPanel actions(String description, JButton... buttons) {
        JPanel section = new JPanel(new BorderLayout(0, 6));
        section.setBorder(BorderFactory.createEmptyBorder(12, 12, 4, 12));
        section.add(new JLabel(description), BorderLayout.NORTH);
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        for (JButton button : buttons) {
            row.add(button);
        }
        section.add(row, BorderLayout.CENTER);
        JPanel top = new JPanel(new BorderLayout());
        top.add(section, BorderLayout.NORTH);
        return top;
    }

    private JButton button(String label, Runnable click) {
        JButton button = new JButton(label);
        button.addActionListener(event -> click.run());
        return button;
    }
}
