package com.example.translations;

import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.DatabaseSession;
import com.example.translations.api.security.UserProfile;
import com.example.translations.api.user.service.UserService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@EnabledIfEnvironmentVariable(named = "TRANSLATIONS_TEST_OWNER_PASSWORD", matches = ".+")
class UserRegistrationIntegrationTests {
    @Autowired DatabaseSession session;
    @Autowired UserService users;
    @Autowired JdbcTemplate jdbc;

    @Test
    void namedUsersAuthenticateChangePasswordsAndInheritPermissions() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        char[] password = ("Ab1!" + UUID.randomUUID()).toCharArray();
        char[] changed = ("Cd2!" + UUID.randomUUID()).toCharArray();
        List<String> created = new ArrayList<>();
        String ownerPassword = System.getenv("TRANSLATIONS_TEST_OWNER_PASSWORD");
        String adminPassword = System.getenv("TRANSLATIONS_TEST_ADMIN_PASSWORD");
        try {
            for (UserProfile profile : UserProfile.values()) {
                session.login(UserProfile.ADMIN.username(), adminPassword.toCharArray());
                String login = "qa_" + profile.name().toLowerCase() + "_" + suffix;
                assertThrows(UserMessageException.class, () -> users.create(login, profile, "weak".toCharArray()));
                users.create(login, profile, password);
                created.add(login);
                assertThrows(UserMessageException.class, () -> users.create(login, profile, password));
                assertTrue(users.getAll().stream().anyMatch(user -> user.username().equals(login)));
                session.logout();
                assertThrows(java.sql.SQLException.class, () -> session.login(login, "wrong".toCharArray()));
                session.login(login, password);
                assertEquals(profile, session.profile());
                assertEquals(login, jdbc.queryForObject("SELECT current_user", String.class));
                assertEquals(profile != UserProfile.TRANSLATOR, jdbc.queryForObject(
                        "SELECT has_column_privilege('translation_orders','real_end_date','UPDATE')", Boolean.class));
                assertEquals(profile == UserProfile.ADMIN, jdbc.queryForObject(
                        "SELECT has_table_privilege('translation_orders','DELETE')", Boolean.class));
                if (profile == UserProfile.ADMIN) {
                    String child = "qa_child_" + suffix;
                    users.create(child, UserProfile.TRANSLATOR, password);
                    created.add(child);
                    session.logout();
                    session.login(child, password);
                    assertEquals(UserProfile.TRANSLATOR, session.profile());
                    session.logout();
                    session.login(login, password);
                } else {
                    assertThrows(UserMessageException.class, users::getAll);
                    assertThrows(DataAccessException.class, () -> jdbc.queryForObject(
                            "SELECT app_security.register_user('forbidden', 'ADMIN', 'invalid')", Object.class));
                    assertThrows(DataAccessException.class, () -> jdbc.execute("SET ROLE translations_admin"));
                }
                session.changePassword(changed);
                assertEquals(login, jdbc.queryForObject("SELECT current_user", String.class));
                session.logout();
                session.login(login, changed);
                assertEquals(profile, session.profile());

                try (var owner = session.connect(session.database(), "postgres", ownerPassword);
                     var query = owner.prepareStatement("""
                             SELECT NOT rolcreaterole AND NOT rolsuper AND rolpassword LIKE 'SCRAM-SHA-256%'
                             FROM pg_authid WHERE rolname = ?
                             """)) {
                    query.setString(1, login);
                    try (var result = query.executeQuery()) {
                        assertTrue(result.next() && result.getBoolean(1));
                    }
                }
            }
        } finally {
            session.logout();
            try (var owner = session.connect(session.database(), "postgres", ownerPassword);
                 var statement = owner.createStatement()) {
                for (String login : created.reversed()) {
                    try (var delete = owner.prepareStatement("DELETE FROM app_security.users WHERE username = ?")) {
                        delete.setString(1, login);
                        delete.executeUpdate();
                    }
                    statement.execute("DROP OWNED BY " + login);
                    statement.execute("DROP ROLE " + login);
                }
            }
            java.util.Arrays.fill(password, '\0');
            java.util.Arrays.fill(changed, '\0');
        }
    }
}
