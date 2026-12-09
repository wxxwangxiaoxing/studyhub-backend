package com.studyhub.app.dto.auth;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PermissionVO {

    private Long id;
    private String permCode;
    private String permName;
    private String module;
    private String description;
}
