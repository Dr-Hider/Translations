package com.example.translations.api.security;

import com.example.translations.api.data.entity.Relation;

import java.util.Arrays;
import java.util.Optional;

public enum UserProfile {
    ADMIN("translations_admin", "Администратор"),
    EMPLOYEE("translations_employee", "Сотрудник"),
    TRANSLATOR("translations_reader", "Переводчик");

    private final String username;
    private final String title;

    UserProfile(String username, String title) {
        this.username = username;
        this.title = title;
    }

    public static Optional<UserProfile> forUsername(String username) {
        return Arrays.stream(values()).filter(profile -> profile.username.equals(username)).findFirst();
    }

    public String username() {
        return username;
    }

    public boolean canCreate(Relation relation) {
        if (!relation.editable()) {
            return false;
        }
        return this == ADMIN || this == EMPLOYEE && switch (relation) {
            case ORDERS, PARTICIPANTS, TARGETS, CLIENTS, LANGUAGES, TYPES, FORMATS -> true;
            default -> false;
        };
    }

    public boolean canEdit(Relation relation) {
        return relation.editable() && (this == ADMIN || this == EMPLOYEE && switch (relation) {
            case ORDERS, PARTICIPANTS, TARGETS -> true;
            default -> false;
        });
    }

    public boolean canDelete(Relation relation) {
        return relation.editable() && (this == ADMIN
                || this == EMPLOYEE && (relation == Relation.PARTICIPANTS || relation == Relation.TARGETS));
    }

    @Override
    public String toString() {
        return title;
    }
}
