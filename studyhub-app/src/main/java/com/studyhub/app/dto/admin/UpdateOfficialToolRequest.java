package com.studyhub.app.dto.admin;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateOfficialToolRequest {
    @Size(max = 100)
    private String name;
    @Size(max = 500)
    private String url;
    @Pattern(regexp = "CHAT|CODING|UTILITY", message = "不支持的工具分类")
    private String category;
    @Size(max = 64)
    private String tag;
    @JsonAlias("isActive")
    private Boolean enabled;
    private Integer sortOrder;
}
