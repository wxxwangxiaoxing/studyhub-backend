package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * RBAC 权限点领域模型（对应 sys_permission）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysPermission {

    private Long id;
    private String permCode;
    private String permName;
    private String module;
    private String description;
}
