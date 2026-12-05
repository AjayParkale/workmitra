package com.workmitra.auth.dto;

public record TokenResponse(String accessToken, String tokenType, int expiresIn) {}
