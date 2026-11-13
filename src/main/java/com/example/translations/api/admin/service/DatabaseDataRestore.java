package com.example.translations.api.admin.service;

import com.example.translations.api.data.entity.Relation;
import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.DatabaseSession;
import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;
import org.postgresql.copy.CopyOut;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Component
class DatabaseDataRestore {
    private static final List<Relation> TABLES = List.of(
            Relation.CLIENTS, Relation.LEADS, Relation.TRANSLATORS, Relation.NOTARIES,
            Relation.LANGUAGES, Relation.TYPES, Relation.FORMATS, Relation.ORDERS,
            Relation.TARGETS, Relation.PARTICIPANTS);

    private final DatabaseSession session;

    DatabaseDataRestore(DatabaseSession session) {
        this.session = session;
    }

    void replace(String archiveDatabase, String username, String password) {
        if (Set.of("postgres", "template0", "template1").contains(session.database())) {
            throw new UserMessageException("Служебную базу нельзя обновить через приложение.");
        }
        try (Connection archive = session.connect(archiveDatabase, username, password);
             Connection working = session.connect(session.database(), username, password);
             Statement statement = working.createStatement()) {
            working.setAutoCommit(false);
            try {
                statement.execute("SET LOCAL lock_timeout = '5s'");
                statement.execute("LOCK TABLE " + TABLES.stream().map(Relation::qualifiedName)
                        .collect(Collectors.joining(", ")) + " IN EXCLUSIVE MODE");
                checkIncomingReplication(statement);
                var source = archive.unwrap(PGConnection.class);
                var target = working.unwrap(PGConnection.class);
                List<String> tableColumns = new ArrayList<>();
                for (Relation table : TABLES) {
                    List<String> columns = columns(working, table);
                    if (!Set.copyOf(columns).equals(Set.copyOf(columns(archive, table)))) {
                        throw new UserMessageException("Состав таблиц в копии отличается от рабочей базы. "
                                + "Откройте эту копию как тестовую базу.");
                    }
                    List<String> quoted = new ArrayList<>();
                    for (String column : columns) {
                        quoted.add(target.escapeIdentifier(column));
                    }
                    tableColumns.add(table.qualifiedName() + " (" + String.join(", ", quoted) + ")");
                }

                for (Relation table : TABLES.reversed()) {
                    statement.executeUpdate("DELETE FROM " + table.qualifiedName());
                }
                for (int index = 0; index < TABLES.size(); index++) {
                    copy(source, target, tableColumns.get(index));
                    restartSequence(archive, working, TABLES.get(index));
                }
                working.commit();
            } catch (SQLException | RuntimeException exception) {
                try {
                    working.rollback();
                } catch (SQLException rollback) {
                    exception.addSuppressed(rollback);
                }
                throw exception;
            }
        } catch (SQLException exception) {
            String message = switch (exception.getSQLState() == null ? "" : exception.getSQLState()) {
                case "55P03", "40P01" -> "Другие операции заняли рабочие данные. Дождитесь их завершения и повторите восстановление.";
                case "42P01", "42703", "23502", "23503", "23505", "23514", "P0001" ->
                        "Данные из копии не подходят для рабочей базы. Откройте копию как тестовую базу.";
                default -> "Не удалось подтвердить обновление рабочих данных. Обновите список перед повторной попыткой.";
            };
            throw new UserMessageException(message, exception);
        }
    }

    private void checkIncomingReplication(Statement statement) throws SQLException {
        try (var rows = statement.executeQuery("""
                SELECT EXISTS (SELECT FROM pg_catalog.pg_subscription
                    WHERE subdbid = (SELECT oid FROM pg_catalog.pg_database WHERE datname = current_database())
                      AND subenabled)
                """)) {
            if (rows.next() && rows.getBoolean(1)) {
                throw new UserMessageException("Эта база получает данные с другого сервера. "
                        + "Остановите входящий обмен перед восстановлением.");
            }
        }
    }

    private List<String> columns(Connection connection, Relation table) throws SQLException {
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT * FROM " + table.qualifiedName() + " LIMIT 0")) {
            var metadata = result.getMetaData();
            List<String> names = new ArrayList<>();
            for (int index = 1; index <= metadata.getColumnCount(); index++) {
                names.add(metadata.getColumnName(index));
            }
            return names;
        }
    }

    private void copy(PGConnection source, PGConnection target, String tableColumns) throws SQLException {
        CopyOut rows = source.getCopyAPI().copyOut("COPY " + tableColumns + " TO STDOUT");
        try {
            CopyIn destination = target.getCopyAPI().copyIn("COPY " + tableColumns + " FROM STDIN");
            try {
                byte[] row;
                while ((row = rows.readFromCopy()) != null) {
                    destination.writeToCopy(row, 0, row.length);
                }
                destination.endCopy();
            } finally {
                if (destination.isActive()) {
                    destination.cancelCopy();
                }
            }
        } finally {
            if (rows.isActive()) {
                rows.cancelCopy();
            }
        }
    }

    private void restartSequence(Connection archive, Connection working, Relation table) throws SQLException {
        Sequence archived = sequence(archive, table);
        Sequence current = sequence(working, table);
        String key = working.unwrap(PGConnection.class).escapeIdentifier(table.key());
        try (var statement = working.createStatement();
             var rows = statement.executeQuery("SELECT max(" + key + ") FROM " + table.qualifiedName())) {
            rows.next();
            Long max = rows.getObject(1, Long.class);
            long next = Math.max(archived.next(), current.next());
            if (max != null) {
                next = Math.max(next, Math.addExact(max, 1));
            }
            statement.execute("ALTER SEQUENCE " + current.name() + " RESTART WITH " + next);
        }
    }

    private Sequence sequence(Connection connection, Relation table) throws SQLException {
        String name;
        try (var statement = connection.prepareStatement("SELECT pg_get_serial_sequence(?, ?)")) {
            statement.setString(1, table.qualifiedName());
            statement.setString(2, table.key());
            try (var result = statement.executeQuery()) {
                result.next();
                name = result.getString(1);
            }
        }
        if (name == null) {
            throw new UserMessageException("В копии отсутствуют настройки нумерации. Откройте её как тестовую базу.");
        }
        try (var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT last_value, is_called FROM " + name)) {
            result.next();
            long value = result.getLong(1);
            return new Sequence(name, result.getBoolean(2) ? Math.addExact(value, 1) : value);
        }
    }

    private record Sequence(String name, long next) {
    }
}
