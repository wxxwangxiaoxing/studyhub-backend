package com.studyhub.app.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class RefreshTokenRequest {

    private String refreshToken;

    private String deviceInfo;
}
