package com.studyhub.app.dto.admin;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateAdminCircleRequest {
    private Long ownerId;
    @Pattern(regexp = "PUBLIC|APPROVAL", message = "不支持的入圈策略")
    private String joinPolicy;
    @Pattern(regexp = "ACTIVE|ARCHIVED", message = "不支持的圈子状态")
    private String status;
    private Boolean recommended;
}
