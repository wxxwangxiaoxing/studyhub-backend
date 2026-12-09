package com.studyhub.app.dto.notification;

import com.studyhub.common.api.PageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class NotificationQueryRequest extends PageQuery {

    private String category = "ALL";
    private boolean unreadOnly = false;
}
