package com.studyhub.app.dto.governance;

import com.studyhub.common.api.PageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ReportQueryRequest extends PageQuery {

    private String status = "ALL";
    private String targetType;
}
