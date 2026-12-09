package com.studyhub.app.dto.auth;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class LoginRequest {

    @NotBlank(message = "账号或邮箱不能为空")
    private String account;

    @NotBlank(message = "密码不能为空")
    private String password;

    private String deviceInfo;
}
