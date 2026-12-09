package com.studyhub.app.dto.doc;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class SaveDocumentRequest {

    @NotBlank(message = "文档标题不能为空")
    @Size(max = 150, message = "文档标题长度不能超过 150 个字符")
    private String title;

    @Size(max = 500, message = "文档摘要长度不能超过 500 个字符")
    private String summary;

    @NotBlank(message = "文档分类不能为空")
    private String category;

    @Size(max = 5, message = "标签数量不能超过 5 个")
    private List<String> tags;

    @NotBlank(message = "文档状态不能为空")
    private String status;

    @NotBlank(message = "文档正文不能为空")
    private String contentMd;
}
