package com.studyhub.app.dto.governance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ResolveReportRequest {

    @NotBlank(message = "处置动作不能为空")
    @Pattern(regexp = "TAKEDOWN|WARN|IGNORE", message = "不支持的处置动作")
    private String action;

    @NotBlank(message = "处置备注不能为空")
    @Size(max = 300, message = "处置备注不能超过 300 个字符")
    private String resolutionNote;
}
