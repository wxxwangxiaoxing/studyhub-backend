package com.studyhub.app.dto.growth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ReadLaterRequest {

    @NotBlank(message = "内容类型不能为空")
    private String itemKind;

    @NotBlank(message = "引用ID不能为空")
    @Size(max = 64, message = "引用ID长度不能超过 64")
    private String refId;

    @NotBlank(message = "标题不能为空")
    @Size(max = 200, message = "标题不能超过 200 个字符")
    private String title;

    @Size(max = 100, message = "来源标签不能超过 100 个字符")
    private String sourceLabel;

    @NotBlank(message = "目标链接不能为空")
    @Size(max = 512, message = "目标链接不能超过 512 个字符")
    private String targetUrl;

    private Boolean isExternal = false;
}
