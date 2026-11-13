package com.example.translations.desktop;

import com.example.translations.api.order.service.OrderService;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;

final class OrderPanel extends JPanel {
    OrderPanel(DesktopWindow window, OrderService service) {
        super(new BorderLayout(8, 12));
        setBorder(BorderFactory.createEmptyBorder(14, 14, 12, 14));
        JTabbedPane operations = new JTabbedPane(JTabbedPane.LEFT);
        operations.addTab("Назначить переводчика", operation(window, "add_translator_to_order",
                "Назначить", "Переводчик назначен.",
                input -> service.addTranslator(id(input[0]), id(input[1])), "ID заказа", "ID переводчика"));
        operations.addTab("Добавить целевой язык", operation(window, "add_target_language",
                "Добавить", "Целевой язык добавлен.",
                input -> service.addLanguage(id(input[0]), id(input[1])), "ID заказа", "ID языка"));
        operations.addTab("Завершить заказ", operation(window, "complete_translation_order",
                "Завершить", "Заказ завершён.", input -> service.complete(id(input[0])), "ID заказа"));
        operations.addTab("Назначить группу", operation(window,
                "assign_translators_to_order · при ошибке откатывается вся группа",
                "Назначить группу", "Группа назначена.", input -> service.assignTranslators(id(input[0]),
                        Arrays.stream(input[1].split(",", -1)).map(OrderPanel::id).toList()),
                "ID заказа", "ID переводчиков через запятую"));
        operations.addTab("Передать заказ", operation(window,
                "Транзакция · удаляет прежнее назначение и добавляет новое",
                "Передать", "Заказ передан другому переводчику.",
                input -> service.transfer(id(input[0]), id(input[1]), id(input[2])),
                "ID заказа", "ID исходного переводчика", "ID нового переводчика"));

        add(operations, BorderLayout.CENTER);
        add(new JLabel("ID записей доступны в разделе «Данные»."), BorderLayout.SOUTH);
    }

    private JPanel operation(DesktopWindow window, String description, String action, String success,
                             java.util.function.Consumer<String[]> execute, String... labels) {
        JPanel form = Dialogs.form();
        JTextField[] inputs = new JTextField[labels.length];
        for (int i = 0; i < labels.length; i++) {
            inputs[i] = new JTextField(20);
            Dialogs.field(form, i, labels[i], inputs[i]);
        }

        JButton button = new JButton(action);
        Dialogs.field(form, labels.length, "", button);
        button.addActionListener(event -> {
            String[] values = Arrays.stream(inputs).map(JTextField::getText).toArray(String[]::new);
            window.run("Выполнение · " + action, () -> {
                execute.accept(values);
                return null;
            }, result -> window.notice(success));
        });

        JPanel top = new JPanel(new BorderLayout());
        top.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        top.add(new JLabel(description), BorderLayout.NORTH);
        JPanel formArea = new JPanel(new FlowLayout(FlowLayout.LEFT));
        formArea.add(form);
        top.add(formArea, BorderLayout.CENTER);
        return top;
    }

    private static long id(String value) {
        try {
            long parsed = Long.parseLong(value.strip());
            if (parsed > 0) {
                return parsed;
            }
        } catch (NumberFormatException ignored) {
        }
        throw new IllegalArgumentException("Укажите положительные целые ID.");
    }
}
