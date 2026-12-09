package com.studyhub.app.dto.growth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class GrantBadgeRequest {

    @NotNull(message = "目标用户ID不能为空")
    private Long userId;

    @NotBlank(message = "徽章编码不能为空")
    private String badgeCode;

    @Size(max = 200, message = "授予理由不能超过 200 个字符")
    private String reason;
}
