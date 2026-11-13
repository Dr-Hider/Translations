package com.example.translations.desktop;

import com.example.translations.api.admin.dto.BackupSchedule;
import com.example.translations.api.admin.dto.BackupScheduleStatus;
import com.example.translations.api.admin.service.BackupScheduleService;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.Optional;

final class BackupSchedulePanel extends JPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Locale RUSSIAN = Locale.forLanguageTag("ru-RU");

    private final DesktopWindow window;
    private final BackupScheduleService service;
    private final JButton create = DesktopStyle.button("Создать расписание", true);
    private final JButton edit = DesktopStyle.button("Изменить", true);
    private final JButton delete = DesktopStyle.button("Убрать расписание", false);
    private final JButton start = DesktopStyle.button("Запустить по запросу", false);
    private final JPanel details = new JPanel(new BorderLayout());
    private BackupScheduleStatus current;

    BackupSchedulePanel(DesktopWindow window, BackupScheduleService service) {
        super(new BorderLayout(0, 10));
        this.window = window;
        this.service = service;
        setBorder(BorderFactory.createEmptyBorder(12, 10, 10, 10));

        JButton refresh = DesktopStyle.button("Обновить", false);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        buttons.add(create);
        buttons.add(edit);
        buttons.add(delete);
        buttons.add(start);
        buttons.add(refresh);
        add(buttons, BorderLayout.NORTH);
        add(details, BorderLayout.CENTER);

        create.addActionListener(event -> configure());
        edit.addActionListener(event -> configure());
        delete.addActionListener(event -> delete());
        start.addActionListener(event -> window.run("Запуск копирования…",
                "Не удалось запустить копирование. Обновите расписание и попробуйте снова.", () -> {
                    service.start();
                    return null;
                }, ignored -> reload("Копирование запрошено.")));
        refresh.addActionListener(event -> reload());
        create.setEnabled(false);
        edit.setVisible(false);
        delete.setVisible(false);
        start.setVisible(false);
    }

    void reload() {
        reload(null);
    }

    private void reload(String message) {
        window.run("Загрузка расписания…",
                "Не удалось загрузить расписание. Проверьте, доступен ли планировщик Windows.",
                service::status, status -> {
                    render(status);
                    if (message != null) {
                        window.notice(message);
                    }
                });
    }

    private void render(Optional<BackupScheduleStatus> status) {
        current = status.orElse(null);
        create.setEnabled(true);
        create.setVisible(current == null);
        edit.setVisible(current != null);
        delete.setVisible(current != null);
        start.setVisible(current != null);

        details.removeAll();
        JPanel card = DesktopStyle.surface(new BorderLayout());
        JPanel fields = Dialogs.form();
        if (current == null) {
            Dialogs.field(fields, 0, "", new JLabel("Автоматическое копирование пока не настроено."));
        } else {
            BackupSchedule schedule = current.schedule();
            Dialogs.field(fields, 0, "Период", new JLabel(schedule.period() + dayDescription(schedule)));
            Dialogs.field(fields, 1, "Время", new JLabel(TIME.format(schedule.time())));
            JTextField folder = new JTextField(schedule.directory().toString(), 34);
            folder.setEditable(false);
            Dialogs.field(fields, 2, "Папка для копий", folder);
            Dialogs.field(fields, 3, "Состояние", new JLabel(current.state()));
            Dialogs.field(fields, 4, "Следующий запуск", new JLabel(current.nextRun()));
            Dialogs.field(fields, 5, "Последний результат", new JLabel(current.lastResult()));
        }
        Dialogs.field(fields, current == null ? 1 : 6, "",
                new JLabel("Копирование работает при входе в Windows. Приложение можно закрыть."));
        card.add(fields, BorderLayout.CENTER);
        details.add(card, BorderLayout.NORTH);
        details.revalidate();
        details.repaint();
    }

    private String dayDescription(BackupSchedule schedule) {
        return switch (schedule.period()) {
            case DAILY -> "";
            case WEEKLY -> " · " + dayName(schedule.day());
            case MONTHLY -> " · " + schedule.day() + "-е число";
        };
    }

    private void configure() {
        BackupSchedule old = current == null ? null : current.schedule();
        JComboBox<BackupSchedule.Period> period = new JComboBox<>(BackupSchedule.Period.values());
        period.setSelectedItem(old == null ? BackupSchedule.Period.WEEKLY : old.period());
        JComboBox<String> weekday = new JComboBox<>();
        for (int day = 1; day <= 7; day++) {
            weekday.addItem(dayName(day));
        }
        weekday.setSelectedIndex(old != null && old.period() == BackupSchedule.Period.WEEKLY ? old.day() - 1 : 6);
        JSpinner monthDay = new JSpinner(new SpinnerNumberModel(
                old != null && old.period() == BackupSchedule.Period.MONTHLY ? old.day() : 1, 1, 31, 1));
        monthDay.setToolTipText("Месяцы без выбранного числа пропускаются.");
        JTextField time = new JTextField(old == null ? "06:00" : TIME.format(old.time()), 8);
        JTextField directory = new JTextField(old == null ? "" : old.directory().toString(), 27);
        directory.setEditable(false);
        JButton browse = DesktopStyle.button("Выбрать папку", false);
        browse.addActionListener(event -> {
            JFileChooser picker = new JFileChooser();
            picker.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
            if (!directory.getText().isBlank()) {
                picker.setSelectedFile(Path.of(directory.getText()).toFile());
            }
            if (picker.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) {
                directory.setText(picker.getSelectedFile().getAbsolutePath());
            }
        });
        JPanel folder = new JPanel(new BorderLayout(6, 0));
        folder.add(directory, BorderLayout.CENTER);
        folder.add(browse, BorderLayout.EAST);
        JPanel form = Dialogs.form();
        Dialogs.field(form, 0, "Период", period);
        Dialogs.field(form, 1, "День недели", weekday);
        Dialogs.field(form, 2, "Число месяца", monthDay);
        Dialogs.field(form, 3, "Время (чч:мм)", time);
        Dialogs.field(form, 4, "Папка для копий", folder);
        Runnable selectPeriod = () -> {
            weekday.setEnabled(period.getSelectedItem() == BackupSchedule.Period.WEEKLY);
            monthDay.setEnabled(period.getSelectedItem() == BackupSchedule.Period.MONTHLY);
        };
        period.addActionListener(event -> selectPeriod.run());
        selectPeriod.run();

        String title = old == null ? "Создать расписание" : "Изменить расписание";
        while (JOptionPane.showOptionDialog(window, form, title, JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE,
                null, new String[]{"Сохранить", "Отмена"}, "Сохранить") == 0) {
            String clock = time.getText().strip();
            if (!clock.matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) {
                JOptionPane.showMessageDialog(window, "Укажите время в формате чч:мм, например 06:00.",
                        title, JOptionPane.WARNING_MESSAGE);
                continue;
            }
            if (directory.getText().isBlank()) {
                JOptionPane.showMessageDialog(window, "Выберите папку для копий.", title, JOptionPane.WARNING_MESSAGE);
                continue;
            }
            var selected = (BackupSchedule.Period) period.getSelectedItem();
            if (selected == BackupSchedule.Period.MONTHLY) {
                try {
                    monthDay.commitEdit();
                } catch (java.text.ParseException exception) {
                    JOptionPane.showMessageDialog(window, "Укажите число месяца от 1 до 31.",
                            title, JOptionPane.WARNING_MESSAGE);
                    continue;
                }
            }
            int day = switch (selected) {
                case DAILY -> 0;
                case WEEKLY -> weekday.getSelectedIndex() + 1;
                case MONTHLY -> (Integer) monthDay.getValue();
            };
            var schedule = new BackupSchedule(selected, day, LocalTime.parse(clock), Path.of(directory.getText()));
            window.run("Сохранение расписания…",
                    "Не удалось сохранить расписание. Проверьте права в Windows и попробуйте снова.", () -> {
                        service.save(schedule, old != null);
                        return null;
                    }, ignored -> reload("Расписание сохранено."));
            return;
        }
    }

    private void delete() {
        if (JOptionPane.showConfirmDialog(window, "Убрать расписание? Уже сохранённые копии останутся в папке.",
                "Удаление расписания", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
            window.run("Удаление расписания…", "Не удалось убрать расписание. Обновите список и попробуйте снова.", () -> {
                service.delete();
                return null;
            }, ignored -> reload("Расписание удалено."));
        }
    }

    private String dayName(int day) {
        return DayOfWeek.of(day).getDisplayName(TextStyle.FULL, RUSSIAN);
    }
}
