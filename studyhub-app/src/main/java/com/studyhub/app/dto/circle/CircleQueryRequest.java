package com.studyhub.app.dto.circle;

import com.studyhub.common.api.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class CircleQueryRequest extends PageQuery {

    @Schema(description = "圈子分类，省略或传 ALL 时查询所有分类")
    private String category;
    @Schema(description = "是否推荐，省略时不按推荐状态筛选")
    private Boolean recommended;
    @Schema(description = "仅查询当前用户已加入的圈子，需要登录", defaultValue = "false")
    private boolean joinedOnly = false;
}
