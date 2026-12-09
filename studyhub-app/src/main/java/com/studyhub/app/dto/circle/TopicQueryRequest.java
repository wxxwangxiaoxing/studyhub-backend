package com.studyhub.app.dto.circle;

import com.studyhub.common.api.PageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class TopicQueryRequest extends PageQuery {

    private String circleId;
    private String kind = "ALL";
}
