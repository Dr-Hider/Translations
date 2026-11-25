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
import java.util.Arrays;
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
        String username = validateLogin(login);
        validateProfile(profile);
        String verifier = passwordVerifier(password);
        save(() -> repository.create(username, profile, verifier), "Не удалось создать пользователя.");
    }

    public boolean canManage(String username) {
        return session.isAdmin() && !username.equals(session.username()) && UserProfile.forUsername(username).isEmpty();
    }

    @Transactional
    public void update(String currentUsername, String login, UserProfile profile, char[] password) {
        requireManagedUser(currentUsername);
        String username = validateLogin(login);
        validateProfile(profile);
        String verifier = password.length == 0 ? null : passwordVerifier(password);
        save(() -> repository.update(currentUsername, username, profile, verifier),
                "Не удалось сохранить изменения пользователя.");
    }

    @Transactional
    public void delete(String username) {
        requireManagedUser(username);
        save(() -> repository.delete(username), "Не удалось удалить пользователя.");
    }

    private String validateLogin(String login) {
        String username = login.strip();
        if (!username.matches("[a-z][a-z0-9_]{2,31}") || username.startsWith("pg_")
                || username.startsWith("translations_")) {
            throw new UserMessageException("Логин должен содержать от 3 до 32 знаков, начинаться со строчной "
                    + "латинской буквы и состоять из строчных латинских букв, цифр и подчёркиваний. "
                    + "Начала pg_ и translations_ зарезервированы.");
        }
        return username;
    }

    private void validateProfile(UserProfile profile) {
        if (profile == null) {
            throw new UserMessageException("Выберите роль пользователя.");
        }
    }

    private String passwordVerifier(char[] password) {
        PasswordPolicy.validate(password);
        char[] copy = password.clone();
        try {
            return PasswordUtil.encodeScramSha256(copy);
        } finally {
            Arrays.fill(copy, '\0');
        }
    }

    private void save(Runnable operation, String fallback) {
        try {
            operation.run();
        } catch (DataAccessException exception) {
            // Keep password verifiers out of SQL diagnostics logged by the UI.
            String state = exception.getMostSpecificCause() instanceof SQLException sql ? sql.getSQLState() : "";
            throw new UserMessageException(switch (state) {
                case "42710", "23505" -> "Этот логин уже занят. Выберите другой.";
                case "P0002", "42704" -> "Учётная запись больше не доступна. Обновите список.";
                case "2BP01" -> "У пользователя есть собственные объекты или отдельные права в PostgreSQL. "
                        + "Перед удалением передайте объекты и отзовите эти права.";
                case "42501" -> "Управлять пользователями может только администратор.";
                default -> fallback + " Проверьте настройки прав доступа.";
            });
        }
    }

    private void requireManagedUser(String username) {
        requireAdmin();
        if (!canManage(username)) {
            throw new UserMessageException("Начальные и собственную учётные записи можно менять через их профиль.");
        }
    }

    private void requireAdmin() {
        if (!session.isAdmin()) {
            throw new UserMessageException("Управлять пользователями может администратор.");
        }
    }
}
