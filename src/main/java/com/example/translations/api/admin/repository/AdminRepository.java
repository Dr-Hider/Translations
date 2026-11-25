package com.example.translations.api.admin.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminRepository {
    private final JdbcTemplate jdbc;

    public AdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String replicationStatus() {
        return jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM pg_publication) AS sources,
                       (SELECT count(DISTINCT subid) FROM pg_stat_subscription) AS subscriptions,
                       (SELECT count(DISTINCT subid) FROM pg_stat_subscription WHERE pid IS NOT NULL) AS receiving,
                       (SELECT count(*) FROM pg_replication_slots WHERE database = current_database()
                         AND slot_type = 'logical' AND active) AS sending
                """, (row, index) -> {
                    int sources = row.getInt("sources");
                    int subscriptions = row.getInt("subscriptions");
                    if (sources == 0 && subscriptions == 0) {
                        return "Для этой базы автоматическая передача данных на другой сервер не настроена.";
                    }
                    return "Подключённых получателей данных: " + row.getInt("sending")
                            + "\nАктивных подключений для получения данных: " + row.getInt("receiving")
                            + " из " + subscriptions;
                });
    }
}
