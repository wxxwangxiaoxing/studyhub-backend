package com.studyhub.app.dto.portal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateCustomToolRequest {

    @NotBlank(message = "工具名称不能为空")
    @Size(max = 64, message = "工具名称不能超过 64 个字符")
    private String name;

    @NotBlank(message = "工具分类不能为空")
    private String category;

    @Size(max = 32, message = "标签不能超过 32 个字符")
    private String tag;

    @Size(max = 255, message = "描述不能超过 255 个字符")
    private String description;

    @NotBlank(message = "工具链接不能为空")
    @Size(max = 512, message = "链接不能超过 512 个字符")
    private String url;
}
