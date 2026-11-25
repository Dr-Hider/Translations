package com.example.translations.api.user.repository;

import com.example.translations.api.security.UserProfile;
import com.example.translations.api.user.dto.UserResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class UserRepository {
    private final JdbcTemplate jdbc;

    public UserRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<UserResponse> getAll() {
        return jdbc.query("SELECT username, profile FROM app_security.users ORDER BY username",
                (row, index) -> new UserResponse(row.getString(1), UserProfile.valueOf(row.getString(2))));
    }

    public void create(String username, UserProfile profile, String verifier) {
        jdbc.query("SELECT app_security.register_user(?, ?, ?)", row -> {}, username, profile.name(), verifier);
    }

    public void update(String currentUsername, String username, UserProfile profile, String verifier) {
        jdbc.query("SELECT app_security.update_user(?, ?, ?, ?)", row -> {},
                currentUsername, username, profile.name(), verifier);
    }

    public void delete(String username) {
        jdbc.query("SELECT app_security.delete_user(?)", row -> {}, username);
    }
}
