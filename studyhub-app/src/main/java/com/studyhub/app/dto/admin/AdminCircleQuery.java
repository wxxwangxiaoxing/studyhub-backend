package com.studyhub.app.dto.admin;

import com.studyhub.common.api.PageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminCircleQuery extends PageQuery {
    private String keyword;
    private String category;
    private String status;
}
