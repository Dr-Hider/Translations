package com.example.translations.api.user.service;

import com.example.translations.api.exception.UserMessageException;
import com.example.translations.api.security.DatabaseSession;
import com.example.translations.api.security.PasswordPolicy;
import com.example.translations.api.security.UserProfile;
import com.example.translations.api.user.dto.UserResponse;
import com.example.translations.api.user.repository.UserRepository;
import org.postgresql.util.PasswordUtil;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.List;

@Service
public class UserService {
    private final DatabaseSession session;
    private final UserRepository repository;

    public UserService(DatabaseSession session, UserRepository repository) {
        this.session = session;
        this.repository = repository;
    }

    public List<UserResponse> getAll() {
        requireAdmin();
        return repository.getAll();
    }

    @Transactional
    public void create(String login, UserProfile profile, char[] password) {
        requireAdmin();
        String username = login.strip();
        if (!username.matches("[a-z][a-z0-9_]{2,31}") || username.startsWith("pg_")
                || username.startsWith("translations_")) {
            throw new UserMessageException("Логин должен содержать от 3 до 32 знаков, начинаться со строчной "
                    + "латинской буквы и состоять из строчных латинских букв, цифр и подчёркиваний. "
                    + "Начала pg_ и translations_ зарезервированы.");
        }
        if (profile == null) {
            throw new UserMessageException("Выберите роль пользователя.");
        }
        PasswordPolicy.validate(password);
        String verifier = PasswordUtil.encodeScramSha256(password.clone());
        try {
            repository.create(username, profile, verifier);
        } catch (DataAccessException exception) {
            // Keep password verifiers out of SQL diagnostics logged by the UI.
            String state = exception.getMostSpecificCause() instanceof SQLException sql ? sql.getSQLState() : "";
            if ("42710".equals(state) || "23505".equals(state)) {
                throw new UserMessageException("Этот логин уже занят. Выберите другой.");
            }
            throw new UserMessageException("Не удалось создать пользователя. Проверьте настройки прав доступа.");
        }
    }

    private void requireAdmin() {
        if (!session.isAdmin()) {
            throw new UserMessageException("Создавать пользователей может администратор.");
        }
    }
}
