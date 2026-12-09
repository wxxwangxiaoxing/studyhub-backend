package com.studyhub.app.dto.ai;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SpeedReadRequest {

    @NotBlank(message = "newsId 不能为空")
    private String newsId;

    @NotBlank(message = "资讯标题不能为空")
    private String title;

    private String url;
}
