package com.example.translations.desktop;

import com.example.translations.api.data.dto.RecordOption;

import javax.swing.*;
import java.awt.*;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class QualificationEditor extends JPanel {
    private final Map<JCheckBox, String> choices = new LinkedHashMap<>();
    private final List<String> initialSelection;

    QualificationEditor(List<RecordOption> catalog, String stored) {
        super(new BorderLayout(0, 5));
        List<String> names = catalog.stream().map(RecordOption::label).toList();
        var selected = storedLanguages(stored, names).stream()
                .map(name -> catalogName(name, names))
                .collect(Collectors.toCollection(LinkedHashSet::new));

        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        for (String name : names) {
            addChoice(list, name, name, selected.remove(name));
        }
        for (String previous : selected) {
            addChoice(list, "Ранее указано: " + previous, previous, true);
        }

        initialSelection = selection();
        add(new JLabel(names.isEmpty() ? "В справочнике пока нет языков." : "Отметьте нужные языки."),
                BorderLayout.NORTH);
        if (!choices.isEmpty()) {
            JScrollPane scroll = DesktopStyle.scroll(list);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            scroll.setPreferredSize(new Dimension(330, Math.min(142, list.getPreferredSize().height + 3)));
            add(scroll, BorderLayout.CENTER);
        }
    }

    boolean hasChanges() {
        return !initialSelection.equals(selection());
    }

    String value() {
        List<String> selected = selection();
        return selected.isEmpty() ? null : String.join("\n", selected);
    }

    private void addChoice(JPanel list, String label, String value, boolean selected) {
        JCheckBox checkbox = new JCheckBox(label, selected);
        choices.put(checkbox, value);
        list.add(checkbox);
    }

    private List<String> selection() {
        return choices.entrySet().stream().filter(entry -> entry.getKey().isSelected())
                .map(Map.Entry::getValue).toList();
    }

    private static List<String> storedLanguages(String stored, List<String> names) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        if (names.stream().anyMatch(stored::equalsIgnoreCase)) {
            return List.of(stored);
        }
        var parts = stored.indexOf('\n') >= 0 || stored.indexOf('\r') >= 0
                ? stored.lines() : Arrays.stream(stored.split(","));
        return parts.map(String::strip).filter(name -> !name.isEmpty()).toList();
    }

    private static String catalogName(String name, List<String> names) {
        return names.contains(name) ? name : names.stream().filter(name::equalsIgnoreCase).findFirst().orElse(name);
    }
}
