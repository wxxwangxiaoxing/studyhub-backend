package com.studyhub.app.dto.auth;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RoleVO {

    private Long id;
    private String roleCode;
    private String roleName;
    private String description;
    private Boolean isSystem;
    private Integer status;
}
