package com.example.translations.api.user.dto;

import com.example.translations.api.security.UserProfile;

public record UserResponse(String username, UserProfile profile) {
}
