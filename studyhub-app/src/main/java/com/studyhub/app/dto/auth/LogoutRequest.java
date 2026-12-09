package com.studyhub.app.dto.auth;

import lombok.Data;

@Data
public class LogoutRequest {

    private String refreshToken;
}
