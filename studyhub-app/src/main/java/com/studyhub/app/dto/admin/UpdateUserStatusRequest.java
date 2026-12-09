package com.studyhub.app.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class UpdateUserStatusRequest {
    @NotBlank
    @Pattern(regexp = "ACTIVE|MUTED|BANNED", message = "不支持的用户状态")
    private String status;
    @Size(max = 255, message = "处置原因不能超过 255 个字符")
    private String reason;
    private LocalDateTime mutedUntil;
}
