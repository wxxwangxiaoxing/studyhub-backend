package com.studyhub.app.dto.admin;

import com.studyhub.common.api.PageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminUserQuery extends PageQuery {
    private String keyword;
    private String role;
    private String status;
}
