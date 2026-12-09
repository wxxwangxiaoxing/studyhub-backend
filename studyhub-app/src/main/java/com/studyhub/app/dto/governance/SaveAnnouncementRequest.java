package com.studyhub.app.dto.governance;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveAnnouncementRequest {

    @NotBlank(message = "公告徽章不能为空")
    @Size(max = 32, message = "徽章长度不能超过 32 个字符")
    private String badge;

    @NotBlank(message = "公告内容不能为空")
    @Size(max = 300, message = "公告内容不能超过 300 个字符")
    private String content;

    @Size(max = 32, message = "链接文案不能超过 32 个字符")
    private String linkText;

    @Size(max = 255, message = "链接地址不能超过 255 个字符")
    private String linkUrl;

    private Boolean isActive = true;
}
