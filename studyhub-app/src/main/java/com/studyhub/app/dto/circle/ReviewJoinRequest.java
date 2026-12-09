package com.studyhub.app.dto.circle;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ReviewJoinRequest {

    @NotNull(message = "请指定审批结果")
    private Boolean approved;

    @Size(max = 255, message = "审批备注不能超过 255 个字符")
    private String reviewNote;
}
