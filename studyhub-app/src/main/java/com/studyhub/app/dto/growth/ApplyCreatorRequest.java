package com.studyhub.app.dto.growth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ApplyCreatorRequest {

    @NotBlank(message = "请填写擅长领域")
    @Size(max = 100, message = "擅长领域长度不能超过 100")
    private String specialty;

    @Size(max = 255, message = "代表笔记链接长度不能超过 255")
    private String sampleDocUrl = "";

    @Size(max = 500, message = "申请说明长度不能超过 500")
    private String reason = "";
}
