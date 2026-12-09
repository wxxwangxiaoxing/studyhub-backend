package com.studyhub.app.dto.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateAiSummaryRequest {

    @NotBlank(message = "总结目标类型不能为空")
    private String targetType;

    @NotBlank(message = "总结目标 ID 不能为空")
    @Size(max = 64, message = "总结目标 ID 长度不能超过 64")
    private String targetId;
}
