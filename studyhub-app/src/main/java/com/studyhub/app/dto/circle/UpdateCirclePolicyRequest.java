package com.studyhub.app.dto.circle;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class UpdateCirclePolicyRequest {

    @NotBlank(message = "入圈策略不能为空")
    private String joinPolicy;
}
