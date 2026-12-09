package com.studyhub.app.dto.auth;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class TokenResponse {

    private String accessToken;
    @JsonIgnore
    private String refreshToken;
    private String tokenType;
    private long expiresIn;
    @JsonIgnore
    private long refreshExpiresIn;
    private AuthUserVO user;
}
