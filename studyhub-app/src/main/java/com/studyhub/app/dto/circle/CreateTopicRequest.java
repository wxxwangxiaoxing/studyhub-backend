package com.studyhub.app.dto.circle;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class CreateTopicRequest {

    @NotBlank(message = "话题类型不能为空")
    private String kind;

    @NotBlank(message = "话题标题不能为空")
    @Size(max = 150, message = "话题标题不能超过 150 个字符")
    private String title;

    @NotBlank(message = "话题正文不能为空")
    private String contentMd;

    @Size(max = 5, message = "标签数量不能超过 5 个")
    private List<String> tags;

    private String relatedDocId;

    private List<String> images;
}
