package com.studyhub.app.dto.ai;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ChatRequest {

    @NotBlank(message = "提问内容不能为空")
    @Size(max = 4000, message = "提问内容不能超过 4000 个字符")
    private String message;
}
