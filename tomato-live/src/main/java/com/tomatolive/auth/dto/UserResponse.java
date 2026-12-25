package com.tomatolive.auth.dto;

import com.tomatolive.auth.entity.UserRole;

import java.util.UUID;

public record UserResponse(UUID id, String email, UserRole role) {
}
