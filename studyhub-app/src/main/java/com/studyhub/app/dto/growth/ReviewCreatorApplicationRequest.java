package com.studyhub.app.dto.growth;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ReviewCreatorApplicationRequest {

    @NotNull(message = "请指定审核结果")
    private Boolean approved;

    @Size(max = 255, message = "审核备注长度不能超过 255")
    private String reviewNote = "";
}
