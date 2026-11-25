package com.example.translations.desktop;

import com.example.translations.api.admin.dto.RestoreMode;
import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.admin.service.BackupScheduleService;
import com.example.translations.api.admin.service.ReplicaService;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.security.UserProfile;
import com.example.translations.api.user.service.UserService;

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
    private final BackupSchedulePanel schedule;
    private final UsersPanel users;

    AdminPanel(DesktopWindow window, AdminService service, DataService dataService,
               ReplicaService replicaService, BackupScheduleService scheduleService, UserService userService) {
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
        users = new UsersPanel(window, userService);
        tools.addTab("Пользователи", users);
        tools.addTab("Резервные копии", actions("Копию можно открыть отдельно или восстановить рабочие данные из неё.",
                button("Создать копию", this::backup), button("Восстановить из копии", this::restore)));
        replicas = new ReplicaPanel(window, service, replicaService);
        tools.addTab("Обмен данными", replicas);
        schedule = new BackupSchedulePanel(window, scheduleService);
        tools.addTab("Расписание копирования", schedule);
        tools.addChangeListener(event -> refreshSelectedTab());
        add(tools, BorderLayout.CENTER);
    }

    void refreshSelectedTab() {
        if (tools.getSelectedIndex() == 0) {
            audit.reload();
        } else if (tools.getSelectedComponent() == replicas) {
            replicas.reload();
        } else if (tools.getSelectedComponent() == schedule) {
            schedule.reload();
        } else if (tools.getSelectedComponent() == users) {
            users.reload();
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
        JComboBox<RestoreMode> modes = new JComboBox<>(RestoreMode.values());
        JPanel form = Dialogs.form();
        Dialogs.field(form, 0, "Режим восстановления", modes);
        Dialogs.field(form, 1, "Имя учётной записи для восстановления", owner);
        Dialogs.field(form, 2, "Пароль", password);
        if (JOptionPane.showConfirmDialog(window, form, "Восстановление из копии",
                JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) {
            RestoreMode mode = (RestoreMode) modes.getSelectedItem();
            if (mode == RestoreMode.REPLACE_CURRENT && !confirmReplacement()) {
                password.setText("");
                return;
            }
            String username = owner.getText().strip();
            char[] secret = password.getPassword();
            password.setText("");
            window.run("Восстановление копии…",
                    "Не удалось восстановить данные. Попробуйте другую копию или обратитесь к администратору.", () -> {
                try {
                    return service.restore(path, username, secret, mode);
                } finally {
                    Arrays.fill(secret, '\0');
                }
            }, database -> showRestored(mode, database));
        }
        password.setText("");
    }

    private boolean confirmReplacement() {
        String message = """
                Рабочие данные вернутся к состоянию на момент создания копии.
                Записи и изменения, сделанные после создания копии, будут потеряны.
                """;
        return JOptionPane.showOptionDialog(window, message, "Перезаписать рабочие данные?",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null,
                new String[]{"Перезаписать", "Отмена"}, "Отмена") == 0;
    }

    private void showRestored(RestoreMode mode, String database) {
        if (mode == RestoreMode.REPLACE_CURRENT) {
            JOptionPane.showMessageDialog(window, "Рабочие данные восстановлены из копии.",
                    "Восстановление завершено", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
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
