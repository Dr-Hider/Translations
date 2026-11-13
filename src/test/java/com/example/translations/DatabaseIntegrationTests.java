package com.example.translations;

import com.example.translations.api.admin.service.AdminService;
import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.data.service.DataService;
import com.example.translations.api.order.dto.OrderFilter;
import com.example.translations.api.order.service.OrderService;
import com.example.translations.api.security.DatabaseSession;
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
        login(DatabaseSession.ADMIN, "ADMIN");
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
            orders.complete(id);
            assertTrue(orders.getPage(Long.toString(id), OrderFilter.COMPLETED, 0)
                    .orders().stream().anyMatch(item -> item.id() == id));
            assertEquals(translators.subList(1, 3).stream().sorted().toList(),
                    orders.getParticipants(id).stream().map(option -> option.id()).sorted().toList());
            assertNotNull(jdbc.queryForObject("SELECT real_end_date FROM translation_orders WHERE order_id = ?",
                    Timestamp.class, id));
            assertTrue(jdbc.queryForObject("""
                    SELECT EXISTS (SELECT FROM audit.dml_log WHERE username = current_user
                      AND table_name = 'translation_orders' AND (new_row->>'order_id')::bigint = ?)
                    """, Boolean.class, id));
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
    void readerCanQueryEveryBusinessRelationAndCannotWrite() throws Exception {
        login(DatabaseSession.READER, "READER");
        try {
            for (Relation relation : Relation.values()) {
                if (relation.schema().equals("public")) {
                    assertFalse(data.getPage(relation, 0).columns().isEmpty(), relation.name());
                    if (relation.editable()) {
                        assertEquals(Boolean.FALSE, jdbc.queryForObject("""
                                SELECT has_table_privilege(current_user, ?, 'INSERT, UPDATE, DELETE, TRUNCATE')
                                """, Boolean.class, relation.qualifiedName()));
                    }
                }
            }
            assertDenied(assertThrows(DataAccessException.class, () -> jdbc.update(
                    "INSERT INTO languages(language_name) VALUES (?)", UUID.randomUUID().toString())));
            assertDenied(assertThrows(DataAccessException.class, () -> jdbc.update(
                    "CALL public.complete_translation_order(?)", 1L)));
            assertDenied(assertThrows(DataAccessException.class, () -> jdbc.queryForList("SELECT * FROM audit.ddl_log")));
            assertThrows(IllegalArgumentException.class, () -> session.changePassword("weak".toCharArray()));

            char[] password = System.getenv("TRANSLATIONS_TEST_READER_PASSWORD").toCharArray();
            try {
                session.changePassword(password);
                assertEquals(DatabaseSession.READER, jdbc.queryForObject("SELECT current_user", String.class));
            } finally {
                Arrays.fill(password, '\0');
            }
        } finally {
            session.logout();
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "TRANSLATIONS_TEST_OWNER_PASSWORD", matches = ".+")
    void auditBackupAndRestore(@TempDir Path directory) throws Exception {
        login(DatabaseSession.ADMIN, "ADMIN");
        String restored = null;
        String password = System.getenv("TRANSLATIONS_TEST_OWNER_PASSWORD");
        try {
            admin.demonstrateDdl();
            assertTrue(jdbc.queryForObject("""
                    SELECT count(DISTINCT command_tag) >= 3 FROM audit.ddl_log
                    WHERE username = current_user AND object_identity LIKE 'public.audit_demo_%'
                    """, Boolean.class));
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

    private void login(String username, String role) throws Exception {
        session.login(username, System.getenv("TRANSLATIONS_TEST_" + role + "_PASSWORD").toCharArray());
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
