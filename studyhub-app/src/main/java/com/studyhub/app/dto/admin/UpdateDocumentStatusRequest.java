package com.studyhub.app.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateDocumentStatusRequest {
    @NotBlank
    @Pattern(regexp = "PUBLISHED|TAKEN_DOWN|DRAFT", message = "不支持的文档状态")
    private String status;
    @NotBlank(message = "状态变更原因不能为空")
    @Size(max = 255, message = "状态变更原因不能超过 255 个字符")
    private String reason;
}
