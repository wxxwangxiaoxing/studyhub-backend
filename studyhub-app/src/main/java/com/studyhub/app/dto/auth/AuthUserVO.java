package com.studyhub.app.dto.auth;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AuthUserVO {

    private Long id;
    private String username;
    private String displayName;
    private String email;
    private String role;
    private List<String> roles;
    private List<String> permissions;
    private Integer status;
    private String avatar;
    private String title;
    private String bio;
    private List<String> interests;
    private Integer streakDays;
    private Boolean checkedInToday;
}
