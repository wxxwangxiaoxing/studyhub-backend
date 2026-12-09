package com.studyhub.app.dto.circle;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class CreateCircleRequest {

    @NotBlank(message = "圈子名称不能为空")
    @Size(max = 80, message = "圈子名称不能超过 80 个字符")
    private String name;

    @NotBlank(message = "圈子分类不能为空")
    private String category;

    @NotBlank(message = "入圈策略不能为空")
    private String joinPolicy;

    @Size(max = 500, message = "圈子简介不能超过 500 个字符")
    private String description;

    private String avatarUrl;

    @Size(max = 10, message = "圈子公约最多 10 条")
    private List<String> rules;
}
