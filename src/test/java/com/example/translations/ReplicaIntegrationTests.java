package com.example.translations;

import com.example.translations.api.admin.service.ReplicaService;
import com.example.translations.api.security.DatabaseSession;
import com.example.translations.api.security.UserProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.DriverManager;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "TRANSLATIONS_REPLICA_TEST_PASSWORD", matches = ".+")
class ReplicaIntegrationTests {
    @Autowired ReplicaService replicas;
    @Autowired DatabaseSession session;
    @Autowired JdbcTemplate jdbc;

    @Test
    void connectsCopiesUpdatesAndDisconnects() throws Exception {
        String password = System.getenv("TRANSLATIONS_REPLICA_TEST_PASSWORD");
        String address = System.getenv("TRANSLATIONS_REPLICA_TEST_ADDRESS");
        String source = session.host() + ":" + session.port();
        session.login(UserProfile.ADMIN, password.toCharArray());
        String targetDatabase = "translations_replica_qa";
        var target = replicas.settings("Проверочная копия", address, targetDatabase, "postgres");
        long client = 0;
        boolean connected = false;
        try (var remote = DriverManager.getConnection("jdbc:postgresql://" + address + "/" + targetDatabase,
                "postgres", password)) {
            replicas.create(target, source, password.toCharArray(), password.toCharArray());
            connected = true;
            assertEquals(target, replicas.list().getFirst());
            await(() -> replicas.status(target, password.toCharArray()).equals("Реплика получает изменения."));
            String name = UUID.randomUUID().toString();
            client = jdbc.queryForObject("INSERT INTO public.clients(last_name) VALUES (?) RETURNING client_id",
                    Long.class, name);
            await(() -> {
                try (var statement = remote.prepareStatement("SELECT count(*) FROM public.clients WHERE last_name = ?")) {
                    statement.setString(1, name);
                    try (var result = statement.executeQuery()) {
                        return result.next() && result.getInt(1) == 1;
                    }
                }
            });

            var changed = replicas.settings("Копия бюро", address, targetDatabase, "postgres");
            replicas.update(target, changed, password.toCharArray(), source, password.toCharArray());
            var saved = replicas.list().getFirst();
            assertEquals(changed.name(), saved.name());
            assertEquals(target.subscription(), saved.subscription());
            await(() -> replicas.status(saved, password.toCharArray()).equals("Реплика получает изменения."));
            replicas.delete(saved, password.toCharArray());
            connected = false;
            assertTrue(replicas.list().isEmpty());
            assertEquals(0L, jdbc.queryForObject("SELECT count(*) FROM pg_replication_slots WHERE slot_name = ?",
                    Long.class, target.subscription()));
            try (var statement = remote.createStatement();
                 var result = statement.executeQuery("SELECT count(*) FROM public.clients")) {
                assertTrue(result.next());
                assertTrue(result.getInt(1) > 0);
            }
        } finally {
            try {
                if (connected) {
                    replicas.delete(target, password.toCharArray());
                }
                if (client != 0) {
                    jdbc.update("DELETE FROM public.clients WHERE client_id = ?", client);
                }
            } finally {
                session.logout();
            }
        }
    }

    private void await(CheckedCondition condition) throws Exception {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(45).toNanos();
        while (System.nanoTime() < deadline) {
            if (condition.evaluate()) {
                return;
            }
            Thread.sleep(250);
        }
        fail("Replication did not finish within 45 seconds");
    }

    @FunctionalInterface
    private interface CheckedCondition {
        boolean evaluate() throws Exception;
    }
}
