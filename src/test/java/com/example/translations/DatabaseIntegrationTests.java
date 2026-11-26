package com.example.translations;

import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.order.dto.OrderFilter;
import com.example.translations.api.order.service.OrderService;
import com.example.translations.api.security.DatabaseSession;
import com.example.translations.api.security.UserProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "TRANSLATIONS_TEST_ADMIN_PASSWORD", matches = ".+")
class DatabaseIntegrationTests {
    @Autowired DatabaseSession session;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataService data;
    @Autowired OrderService orders;
    @Autowired AdminService admin;

    @Test
    void proceduresTriggersAndRollback() throws Exception {
        login(UserProfile.ADMIN);
        long order = 0;
        try {
            long original = firstId(Relation.LANGUAGES);
            long target = jdbc.queryForObject("SELECT min(language_id) FROM languages WHERE language_id <> ?",
                    Long.class, original);
            List<Long> translators = jdbc.queryForList("SELECT translator_id FROM translators ORDER BY translator_id LIMIT 3",
                    Long.class);
            LocalDateTime now = LocalDateTime.now();
            order = data.create(Relation.ORDERS, Map.ofEntries(
                    Map.entry("client_id", firstId(Relation.CLIENTS)),
                    Map.entry("lead_id", firstId(Relation.LEADS)),
                    Map.entry("translation_type_id", firstId(Relation.TYPES)),
                    Map.entry("original_language_id", original),
                    Map.entry("input_format_id", firstId(Relation.FORMATS)),
                    Map.entry("output_format_id", firstId(Relation.FORMATS)),
                    Map.entry("words_count", 6500),
                    Map.entry("request_date", Timestamp.valueOf(now)),
                    Map.entry("planned_end_date", Timestamp.valueOf(now.plusDays(1))),
                    Map.entry("price", 1000)
            ));

            long id = order;
            var page = orders.getPage(Long.toString(id), OrderFilter.WAITING, 0);
            assertTrue(page.orders().stream().anyMatch(item -> item.id() == id && item.difficult()));
            assertTrue(orders.getPage(Long.toString(id), OrderFilter.COMPLETED, 0)
                    .orders().stream().noneMatch(item -> item.id() == id));
            assertTrue(data.getOptions(Relation.ORDERS).stream().anyMatch(option -> option.id() == id));
            assertEquals(Boolean.TRUE, jdbc.queryForObject(
                    "SELECT is_difficult FROM translation_orders WHERE order_id = ?", Boolean.class, id));
            assertThrows(DataAccessException.class, () -> data.update(Relation.ORDERS, id,
                    Map.of("planned_end_date", Timestamp.valueOf(now.minusDays(1)))));
            assertThrows(DataAccessException.class, () -> data.create(Relation.TARGETS,
                    Map.of("order_id", id, "language_id", original)));
            orders.addLanguage(id, target);
            assertTrue(data.getPage(Relation.TARGETS, 0).rows().stream().anyMatch(row ->
                    row.get("order_id").equals(id) && row.get("target_language") instanceof String));
            assertThrows(DataAccessException.class, () -> data.update(Relation.ORDERS, id,
                    Map.of("original_language_id", target)));

            orders.addTranslator(id, translators.get(0));
            assertTrue(data.getPage(Relation.PARTICIPANTS, 0).rows().stream().anyMatch(row ->
                    row.get("order_id").equals(id) && row.get("translator_name") instanceof String));
            assertThrows(DataAccessException.class, () -> orders.assignTranslators(id,
                    List.of(translators.get(1), translators.get(0))));
            assertEquals(List.of(translators.get(0)), participants(id));
            orders.assignTranslators(id, List.of(translators.get(1)));
            assertThrows(DataAccessException.class, () -> orders.transfer(id, translators.get(0), translators.get(1)));
            assertEquals(translators.subList(0, 2), participants(id));
            orders.transfer(id, translators.get(0), translators.get(2));
            assertEquals(translators.subList(1, 3), participants(id));
            assertTrue(data.getPage(Relation.WORKLOAD, 0).rows().stream().anyMatch(row ->
                    row.get("translator_id").equals(translators.get(2))
                            && ((Number) row.get("active_orders")).longValue() > 0));
            data.update(Relation.ORDERS, id, Map.of(
                    "request_date", Timestamp.valueOf(now.minusDays(3)),
                    "planned_end_date", Timestamp.valueOf(now.minusDays(2))));
            var late = orders.getPage(Long.toString(id), OrderFilter.OVERDUE, 0).orders().stream()
                    .filter(item -> item.id() == id).findFirst().orElseThrow();
            assertEquals("Просрочен", late.status());
            long expectedSeconds = jdbc.queryForObject("""
                    SELECT floor(extract(epoch FROM overdue_duration))::bigint
                    FROM public.overdue_orders WHERE order_id = ?
                    """, Long.class, id);
            assertTrue(late.overdueBy().toSeconds() > 0);
            assertTrue(expectedSeconds - late.overdueBy().toSeconds() >= 0
                    && expectedSeconds - late.overdueBy().toSeconds() < 30);
            orders.complete(id);
            assertTrue(orders.getPage(Long.toString(id), OrderFilter.COMPLETED, 0)
                    .orders().stream().anyMatch(item -> item.id() == id && item.overdueBy() == null));
            assertEquals(translators.subList(1, 3).stream().sorted().toList(),
                    orders.getParticipants(id).stream().map(option -> option.id()).sorted().toList());
            assertNotNull(jdbc.queryForObject("SELECT real_end_date FROM translation_orders WHERE order_id = ?",
                    Timestamp.class, id));
            assertTrue(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT FROM audit.dml_log WHERE username = current_user
                      AND table_name = 'translation_orders' AND (new_row->>'order_id')::bigint = ?)
                    """, Boolean.class, id));
            orders.reopen(id);
            assertNull(data.getRecord(Relation.ORDERS, id).get("real_end_date"));
            assertTrue(orders.getPage(Long.toString(id), OrderFilter.OVERDUE, 0)
                    .orders().stream().anyMatch(item -> item.id() == id));
            assertThrows(UserMessageException.class, () -> orders.reopen(id));
        } finally {
            try {
                if (order != 0) {
                    data.delete(Relation.ORDERS, order);
                }
            } finally {
                session.logout();
            }
        }
    }

    @Test
    void translatorCanQueryEveryBusinessRelationAndCannotWrite() throws Exception {
        login(UserProfile.TRANSLATOR);
        try {
            for (Relation relation : Relation.values()) {
                if (relation.schema().equals("public")) {
                    assertFalse(data.getPage(relation, 0).columns().isEmpty(), relation.name());
                    if (relation.editable()) {
                        assertEquals(Boolean.FALSE, jdbc.queryForObject("""
                                SELECT has_any_column_privilege(?, 'INSERT, UPDATE')
                                    OR has_table_privilege(?, 'DELETE, TRUNCATE')
                                """, Boolean.class, relation.qualifiedName(), relation.qualifiedName()));
                    }
                }
            }
            assertDenied(assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO languages(language_name) VALUES (?)", UUID.randomUUID().toString())));
            assertDenied(assertThrows(DataAccessException.class, () -> jdbc.update(
                    "CALL public.complete_translation_order(?)", 1L)));
            assertDenied(assertThrows(DataAccessException.class, () -> orders.reopen(1L)));
            assertDenied(assertThrows(DataAccessException.class, () -> jdbc.queryForList("SELECT * FROM audit.ddl_log")));
            assertThrows(IllegalArgumentException.class, () -> session.changePassword("weak".toCharArray()));

            char[] password = password(UserProfile.TRANSLATOR);
            try {
                session.changePassword(password);
                assertEquals(UserProfile.TRANSLATOR.username(), jdbc.queryForObject("SELECT current_user", String.class));
            } finally {
                Arrays.fill(password, '\0');
            }
        } finally {
            session.logout();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TRANSLATIONS_TEST_EMPLOYEE_PASSWORD", matches = ".+")
    void employeeCanManageOrdersAndAddReferenceData() throws Exception {
        login(UserProfile.EMPLOYEE);
        long client = 0;
        long language = 0;
        long type = 0;
        long format = 0;
        long order = 0;
        try {
            for (Relation relation : Relation.values()) {
                if (!relation.schema().equals("public")) {
                    continue;
                }
                String name = relation.qualifiedName();
                assertEquals(Boolean.TRUE, jdbc.queryForObject(
                        "SELECT has_table_privilege(?, 'SELECT')", Boolean.class, name), name);
                assertEquals(UserProfile.EMPLOYEE.canCreate(relation), jdbc.queryForObject(
                        "SELECT has_any_column_privilege(?, 'INSERT')", Boolean.class, name), name);
                assertEquals(UserProfile.EMPLOYEE.canEdit(relation), jdbc.queryForObject(
                        "SELECT has_any_column_privilege(?, 'UPDATE')", Boolean.class, name), name);
                assertEquals(UserProfile.EMPLOYEE.canDelete(relation), jdbc.queryForObject(
                        "SELECT has_table_privilege(?, 'DELETE')", Boolean.class, name), name);
                assertEquals(Boolean.FALSE, jdbc.queryForObject(
                        "SELECT has_table_privilege(?, 'TRUNCATE')", Boolean.class, name), name);
            }
            assertDenied(assertThrows(DataAccessException.class,
                    () -> jdbc.update("DELETE FROM public.translation_orders WHERE false")));
            assertDenied(assertThrows(DataAccessException.class,
                    () -> jdbc.update("UPDATE public.clients SET first_name = 'Проверка' WHERE false")));
            assertDenied(assertThrows(DataAccessException.class,
                    () -> jdbc.update("DELETE FROM public.languages WHERE false")));
            assertDenied(assertThrows(DataAccessException.class,
                    () -> jdbc.update("UPDATE public.translators SET info = 'Проверка' WHERE false")));
            assertDenied(assertThrows(DataAccessException.class,
                    () -> jdbc.queryForList("SELECT * FROM audit.dml_log")));

            String suffix = UUID.randomUUID().toString();
            assertThrows(UserMessageException.class, () -> data.create(Relation.CLIENTS, Map.of()));
            client = data.create(Relation.CLIENTS, Map.of("last_name", "Проверка " + suffix, "first_name", "Иван"));
            language = data.create(Relation.LANGUAGES, Map.of("language_name", "Проверка " + suffix));
            type = data.create(Relation.TYPES, Map.of("type_name", "Проверка " + suffix));
            format = data.create(Relation.FORMATS, Map.of("format_name", "Проверка " + suffix));
            order = data.create(Relation.ORDERS, Map.of(
                    "client_id", client, "lead_id", firstId(Relation.LEADS), "translation_type_id", type,
                    "original_language_id", firstId(Relation.LANGUAGES), "input_format_id", format,
                    "output_format_id", format, "words_count", 100,
                    "planned_end_date", Timestamp.valueOf(LocalDateTime.now().plusDays(1)), "price", 1000));
            data.update(Relation.ORDERS, order, Map.of("notes", "Правка сотрудника"));
            assertEquals("Правка сотрудника", data.getRecord(Relation.ORDERS, order).get("notes"));
            assertDenied(assertThrows(DataAccessException.class,
                    () -> jdbc.update("UPDATE public.translation_orders SET order_id = order_id WHERE false")));

            var translators = jdbc.queryForList("SELECT translator_id FROM translators ORDER BY translator_id LIMIT 3",
                    Long.class);
            orders.addLanguage(order, language);
            long orderId = order;
            long addedLanguage = language;
            long original = firstId(Relation.LANGUAGES);
            long other = jdbc.queryForObject("SELECT min(language_id) FROM languages WHERE language_id <> ?",
                    Long.class, original);
            orders.updateLanguages(order, Set.of(addedLanguage), Set.of(addedLanguage, other));
            assertEquals(Set.of(addedLanguage, other), Set.copyOf(orders.getTargetLanguageIds(order)));
            assertThrows(DataAccessException.class, () ->
                    orders.updateLanguages(orderId, Set.of(addedLanguage, other), Set.of(original)));
            assertEquals(Set.of(addedLanguage, other), Set.copyOf(orders.getTargetLanguageIds(order)));
            orders.updateLanguages(order, Set.of(addedLanguage, other), Set.of(other));

            long first = translators.getFirst();
            long second = translators.get(1);
            long third = translators.get(2);
            orders.updateTranslators(order, Set.of(), Set.of(first, second));
            assertThrows(UserMessageException.class, () ->
                    orders.updateTranslators(orderId, Set.of(), Set.of(third)));
            assertEquals(List.of(first, second), participants(order));
            assertThrows(DataAccessException.class, () ->
                    orders.updateTranslators(orderId, Set.of(first, second), Set.of(first, Long.MAX_VALUE)));
            assertEquals(List.of(first, second), participants(order));
            orders.updateTranslators(order, Set.of(first, second), Set.of(second, third));
            assertEquals(List.of(second, third), participants(order));
            orders.updateTranslators(order, Set.of(second, third), Set.of());
            assertTrue(participants(order).isEmpty());
            orders.updateTranslators(order, Set.of(), Set.of(third));
            orders.complete(order);
            assertNotNull(data.getRecord(Relation.ORDERS, order).get("real_end_date"));
            assertThrows(UserMessageException.class, () -> orders.updateLanguages(orderId, Set.of(other), Set.of()));
            orders.reopen(order);
            assertNull(data.getRecord(Relation.ORDERS, order).get("real_end_date"));
            assertEquals(List.of(third), participants(order));
            assertEquals(List.of(other), orders.getTargetLanguageIds(order));
            orders.complete(order);
        } finally {
            session.logout();
            try {
                login(UserProfile.ADMIN);
                if (order != 0) {
                    data.delete(Relation.ORDERS, order);
                }
                if (format != 0) {
                    data.delete(Relation.FORMATS, format);
                }
                if (type != 0) {
                    data.delete(Relation.TYPES, type);
                }
                if (language != 0) {
                    data.delete(Relation.LANGUAGES, language);
                }
                if (client != 0) {
                    data.delete(Relation.CLIENTS, client);
                }
            } finally {
                session.logout();
            }
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TRANSLATIONS_TEST_OWNER_PASSWORD", matches = ".+")
    void auditBackupAndRestore(@TempDir Path directory) throws Exception {
        login(UserProfile.ADMIN);
        String restored = null;
        String password = System.getenv("TRANSLATIONS_TEST_OWNER_PASSWORD");
        try {
            String table = "public.audit_test_" + UUID.randomUUID().toString().replace("-", "");
            try (var connection = session.getConnection();
                 var statement = connection.createStatement()) {
                connection.setAutoCommit(false);
                statement.execute("CREATE TABLE " + table + " (id integer)");
                statement.execute("ALTER TABLE " + table + " ADD COLUMN note text");
                statement.execute("DROP TABLE " + table);
                connection.commit();
            }
            assertTrue(jdbc.queryForObject("""
                    SELECT count(DISTINCT command_tag) >= 3 FROM audit.ddl_log
                    WHERE username = current_user AND object_identity = ?
                    """, Boolean.class, table));
            assertFalse(admin.replicationStatus().isBlank());
            assertFalse(admin.replicationStatus().contains("wal_level"));

            Path backup = directory.resolve("translations.dump");
            admin.backup(backup);
            restored = admin.restore(backup, "postgres", password.toCharArray());
            try (var connection = session.connect(restored, "postgres", password);
                 var statement = connection.createStatement();
                 var rows = statement.executeQuery("SELECT count(*) FROM public.translation_orders")) {
                assertTrue(rows.next());
                assertEquals(jdbc.queryForObject("SELECT count(*) FROM public.translation_orders", Long.class),
                        rows.getLong(1));
            }
        } finally {
            try {
                if (restored != null) {
                    try (var connection = session.connect("postgres", "postgres", password);
                         var statement = connection.createStatement()) {
                        statement.execute("DROP DATABASE " + restored);
                    }
                }
            } finally {
                session.logout();
            }
        }
    }

    private void login(UserProfile profile) throws Exception {
        char[] password = password(profile);
        try {
            session.login(profile, password);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    private char[] password(UserProfile profile) {
        return System.getenv("TRANSLATIONS_TEST_" + profile.name() + "_PASSWORD").toCharArray();
    }

    private long firstId(Relation relation) {
        return jdbc.queryForObject("SELECT min(" + relation.key() + ") FROM " + relation.qualifiedName(), Long.class);
    }

    private List<Long> participants(long order) {
        return jdbc.queryForList("SELECT translator_id FROM order_participants WHERE order_id = ? ORDER BY translator_id",
                Long.class, order);
    }

    private void assertDenied(DataAccessException exception) {
        assertEquals("42501", assertInstanceOf(PSQLException.class, exception.getMostSpecificCause()).getSQLState());
    }
}
