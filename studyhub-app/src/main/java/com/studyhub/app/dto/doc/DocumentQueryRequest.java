package com.studyhub.app.dto.doc;

import com.studyhub.common.api.PageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DocumentQueryRequest extends PageQuery {

    private String category;
    private String keyword;
    private String status;
}
