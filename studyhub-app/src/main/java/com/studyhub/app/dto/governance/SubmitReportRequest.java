package com.studyhub.app.dto.governance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SubmitReportRequest {

    @NotBlank(message = "举报目标类型不能为空")
    private String targetType;

    @NotBlank(message = "举报目标ID不能为空")
    private String targetId;

    @NotBlank(message = "举报原因不能为空")
    @Size(max = 64, message = "举报原因不能超过 64 个字符")
    private String reason;

    @Size(max = 300, message = "补充说明不能超过 300 个字符")
    private String detail;
}
