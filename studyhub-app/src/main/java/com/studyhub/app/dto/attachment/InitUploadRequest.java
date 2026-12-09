package com.studyhub.app.dto.attachment;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class InitUploadRequest {

    @NotBlank(message = "文件名不能为空")
    @Size(max = 255, message = "文件名长度不能超过 255")
    private String fileName;

    @Positive(message = "文件大小必须大于 0")
    private long sizeBytes;

    private String sha256;

    private String mimeType;

    @Size(max = 255, message = "附件描述不能超过 255 个字符")
    private String description;

    @NotBlank(message = "请先保存文档再上传附件")
    @Size(max = 64, message = "文档编号长度不能超过 64")
    private String docId;
}
