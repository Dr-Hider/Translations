package com.example.translations.desktop;

import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.admin.service.ReplicaService;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.security.UserProfile;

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
    private final ReplicaPanel replicas;

    AdminPanel(DesktopWindow window, AdminService service, DataService dataService, ReplicaService replicaService) {
        super(new BorderLayout());
        this.window = window;
        this.service = service;

        audit = new RelationPanel(window, dataService, UserProfile.ADMIN, Relation.DML, Relation.DDL);
        JPanel logs = new JPanel(new BorderLayout());
        logs.add(actions("Журнал изменений записей и структуры базы.",
                button("Проверить журнал структуры", () -> window.run("Проверка журнала…", () -> {
                    service.demonstrateDdl();
                    return null;
                }, result -> audit.showRelation(Relation.DDL)))), BorderLayout.NORTH);
        logs.add(audit, BorderLayout.CENTER);

        tools.addTab("Журнал изменений", logs);
        tools.addTab("Резервные копии", actions("Восстановленные данные сохраняются отдельно от рабочих.",
                button("Создать копию", this::backup), button("Восстановить из копии", this::restore)));
        replicas = new ReplicaPanel(window, service, replicaService);
        tools.addTab("Обмен данными", replicas);
        tools.addTab("Расписание копирования", actions("Еженедельное резервное копирование.",
                button("Показать расписание", () -> window.run("Загрузка расписания…",
                        "Расписание недоступно. Проверьте, настроено ли копирование в планировщике Windows.",
                        service::schedulerStatus, status -> Dialogs.showText(window, "Расписание копирования", status))),
                button("Запустить по запросу", () -> window.run("Запуск копирования…",
                        "Не удалось запустить копирование. Проверьте, включено ли расписание.", () -> {
                    service.runScheduledBackup();
                    return null;
                }, result -> window.notice("Запрос на копирование принят. Результат появится в расписании."))),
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
        } else if (tools.getSelectedComponent() == replicas) {
            replicas.reload();
        }
    }

    private void backup() {
        JFileChooser picker = picker();
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        picker.setSelectedFile(new java.io.File("translations_" + timestamp + ".dump"));
        if (picker.showSaveDialog(window) == JFileChooser.APPROVE_OPTION) {
            Path path = picker.getSelectedFile().toPath();
            window.run("Резервное копирование…",
                    "Не удалось создать копию. Проверьте доступ к выбранной папке и свободное место.", () -> {
                service.backup(path);
                return path.toAbsolutePath();
            }, saved -> Dialogs.showText(window, "Копия создана", "Файл «" + saved.getFileName()
                    + "» сохранён в выбранной папке."));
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
        Dialogs.field(form, 0, "Имя учётной записи для восстановления", owner);
        Dialogs.field(form, 1, "Пароль", password);
        if (JOptionPane.showConfirmDialog(window, form, "Восстановление в отдельную базу",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            String username = owner.getText().strip();
            char[] secret = password.getPassword();
            password.setText("");
            window.run("Восстановление копии…",
                    "Не удалось восстановить данные. Попробуйте другую копию или обратитесь к администратору.", () -> {
                try {
                    return service.restore(path, username, secret);
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, this::showRestored);
        }
    }

    private void showRestored(String database) {
        int choice = JOptionPane.showOptionDialog(window,
                "Данные из копии восстановлены отдельно от рабочих.", "Восстановление завершено",
                JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null,
                new String[]{"Закрыть", "Скопировать имя восстановленной базы"}, "Закрыть");
        if (choice == 1) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(
                    new java.awt.datatransfer.StringSelection(database), null);
            window.notice("Имя восстановленной базы скопировано.");
        }
    }

    private JFileChooser picker() {
        JFileChooser picker = new JFileChooser();
        picker.setFileFilter(new FileNameExtensionFilter("Резервные копии", "dump"));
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
        JButton button = DesktopStyle.button(label, false);
        button.addActionListener(event -> click.run());
        return button;
    }
}
