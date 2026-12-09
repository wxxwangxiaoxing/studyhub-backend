package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * RBAC 角色领域模型（对应 sys_role）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysRole {

    private Long id;
    private String roleCode;
    private String roleName;
    private String description;
    private Boolean isSystem;
    private Integer status;
    private LocalDateTime createdAt;
}
