package com.example.translations.desktop;

import com.example.translations.api.data.dto.RecordOption;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.UserProfile;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class UserFacingPresentationTests {
    @Test
    void showsNewOrderButtonAtMinimumWindowWidthForEditors() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            for (UserProfile profile : UserProfile.values()) {
                OrdersPanel orders = new OrdersPanel(null, null, null, profile);
                orders.setSize(800, 500);
                JButton button = findButton(orders, JButton.class, "+ Новый заказ");
                if (profile == UserProfile.TRANSLATOR) {
                    assertNull(button);
                } else {
                    assertNotNull(button, profile.name());
                    assertTrue(button.getWidth() > 0 && button.getHeight() > 0, profile.name());
                    assertEquals(new Rectangle(0, 0, button.getWidth(), button.getHeight()),
                            button.getVisibleRect(), profile.name());
                }
            }
        });
    }

    @Test
    void requiresClientDetailsAccordingToClientType() {
        Map<String, Object> person = Map.of("first_name", "Иван", "last_name", "Иванов");
        Map<String, Object> company = Map.of("is_legal_entity", true, "company_name", "Полюс");
        assertDoesNotThrow(() -> DataService.validateClientDetails(Map.of(), person));
        assertDoesNotThrow(() -> DataService.validateClientDetails(Map.of(), company));
        assertThrows(UserMessageException.class, () -> DataService.validateClientDetails(Map.of(), Map.of()));
        assertThrows(UserMessageException.class,
                () -> DataService.validateClientDetails(Map.of(), Map.of("first_name", "Иван", "last_name", " ")));
        assertThrows(UserMessageException.class,
                () -> DataService.validateClientDetails(person, Map.of("is_legal_entity", true)));
        assertThrows(UserMessageException.class,
                () -> DataService.validateClientDetails(company, Map.of("is_legal_entity", false)));
        Map<String, Object> cleared = new HashMap<>();
        cleared.put("first_name", null);
        assertThrows(UserMessageException.class, () -> DataService.validateClientDetails(person, cleared));
    }

    @Test
    void selectsCatalogLanguagesWithoutDiscardingExistingQualifications() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var options = List.of(new RecordOption(1L, "Английский"), new RecordOption(2L, "Китайский"));
            var editor = new QualificationEditor(options, "английский, немецкий");
            var english = findButton(editor, JCheckBox.class, "Английский");
            var chinese = findButton(editor, JCheckBox.class, "Китайский");
            var german = findButton(editor, JCheckBox.class, "Ранее указано: немецкий");
            assertTrue(english.isSelected());
            assertTrue(german.isSelected());
            assertFalse(chinese.isSelected());
            assertFalse(editor.hasChanges());

            chinese.setSelected(true);
            assertTrue(editor.hasChanges());
            assertEquals("Английский\nКитайский\nнемецкий", editor.value());

            german.setSelected(false);
            var restored = new QualificationEditor(options, editor.value());
            assertFalse(restored.hasChanges());
            assertEquals("Английский, Китайский", RecordPresentation.value("info", restored.value()));
        });
    }

    private <T extends AbstractButton> T findButton(Container container, Class<T> type, String text) {
        container.doLayout();
        for (Component child : container.getComponents()) {
            if (type.isInstance(child) && text.equals(type.cast(child).getText())) {
                return type.cast(child);
            }
            if (child instanceof Container nested) {
                T button = findButton(nested, type, text);
                if (button != null) {
                    return button;
                }
            }
        }
        return null;
    }

    @Test
    void formatsOverdueTimeForStaff() {
        assertEquals("Меньше минуты", DesktopStyle.duration(Duration.ofSeconds(1)));
        assertEquals("7 мин", DesktopStyle.duration(Duration.ofMinutes(7)));
        assertEquals("3 ч 20 мин", DesktopStyle.duration(Duration.ofMinutes(200)));
        assertEquals("2 д 5 ч", DesktopStyle.duration(Duration.ofHours(53)));
    }

    @Test
    void exposesOrderNumbersAndNamesWithoutInternalKeys() {
        for (Relation relation : Relation.values()) {
            assertTrue(RecordPresentation.fields(relation).stream()
                    .noneMatch(field -> field.endsWith("_id") && !field.equals("order_id")), relation.name());
            assertTrue(RecordPresentation.fields(relation).stream()
                    .noneMatch(field -> "Поле".equals(RecordEditor.label(field))), relation.name());
        }
        assertEquals("Заказ № 12 · Соколова Мария", RecordPresentation.name(Relation.PARTICIPANTS,
                Map.of("order_id", 12L, "participant_id", 58L, "translator_name", "Соколова Мария")));
        assertEquals("Переводчики", RecordPresentation.value("table_name", "translators"));
        assertEquals("Проверка журнала", RecordPresentation.value("object_identity", "public.audit_demo_f7f7"));
    }

    @Test
    void translatesKnownFailuresAndSuppressesUnexpectedDetails() {
        String fallback = "Попробуйте снова.";
        SQLException duplicate = new PSQLException(new ServerErrorMessage(
                "SERROR\0C23505\0Mduplicate key\0nuq_order_translator\0"));
        SQLException dates = new PSQLException(new ServerErrorMessage(
                "SERROR\0CP0001\0MПлановая дата окончания (2026-11-12) не может быть раньше даты запроса (2026-11-13)\0"));
        assertEquals("Этот переводчик уже назначен на заказ.", ErrorMessages.message(duplicate, fallback));
        assertEquals("Плановый срок не может быть раньше даты запроса. Проверьте обе даты.",
                ErrorMessages.message(dates, fallback));
        assertEquals("Пароль не подошёл. Проверьте пароль и выбранный профиль.",
                ErrorMessages.message(new SQLException("FATAL: password authentication failed", "28P01"), fallback));
        assertEquals("Выберите другой файл.", ErrorMessages.message(
                new UserMessageException("Выберите другой файл.", new IOException("pg_restore: archive error")), fallback));
        assertEquals(fallback, ErrorMessages.message(new IOException("pg_dump: connection refused"), fallback));
        assertEquals(fallback, ErrorMessages.message(new SQLException("select * from audit.ddl_log", "42P01"), fallback));
    }
}
