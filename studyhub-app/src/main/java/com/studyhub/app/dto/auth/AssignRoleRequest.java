package com.studyhub.app.dto.auth;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class AssignRoleRequest {

    @NotEmpty(message = "至少需要指定一个角色编码")
    private List<String> roleCodes;
}
