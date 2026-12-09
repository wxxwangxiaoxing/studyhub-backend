package com.studyhub.app.dto.admin;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveOfficialToolRequest {
    @NotBlank(message = "工具名称不能为空")
    @Size(max = 100)
    private String name;
    @NotBlank(message = "工具地址不能为空")
    @Size(max = 500)
    private String url;
    @NotBlank
    @Pattern(regexp = "CHAT|CODING|UTILITY", message = "不支持的工具分类")
    private String category;
    @Size(max = 64)
    private String tag;
    @JsonAlias("enabled")
    private Boolean isActive;
    private Integer sortOrder;
}
