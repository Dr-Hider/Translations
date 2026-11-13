package com.example.translations.api.admin.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class AdminRepository {
    private final JdbcTemplate jdbc;

    public AdminRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void demonstrateDdl() {
        String table = "public.audit_demo_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE TABLE " + table + " (id integer)");
        jdbc.execute("ALTER TABLE " + table + " ADD COLUMN note text");
        jdbc.execute("DROP TABLE " + table);
    }

    public String replicationStatus() {
        return "wal_level = " + jdbc.queryForObject("SHOW wal_level", String.class)
                + "\n\nПубликации\n" + jdbc.queryForList(
                        "SELECT pubname FROM pg_publication ORDER BY pubname")
                + "\n\nПодписки\n" + jdbc.queryForList(
                        "SELECT subname, pid, received_lsn, latest_end_time FROM pg_stat_subscription ORDER BY subname")
                + "\n\nСлоты\n" + jdbc.queryForList(
                        "SELECT slot_name, slot_type, active FROM pg_replication_slots ORDER BY slot_name")
                + "\n\nПодключённые реплики\n" + jdbc.queryForList(
                        "SELECT application_name, state, sync_state FROM pg_stat_replication ORDER BY application_name");
    }
}
