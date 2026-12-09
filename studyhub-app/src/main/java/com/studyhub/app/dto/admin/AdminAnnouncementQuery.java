package com.studyhub.app.dto.admin;

import com.studyhub.app.dto.governance.AnnouncementVO;
import com.studyhub.common.api.PageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AdminAnnouncementQuery extends PageQuery {
    private String keyword;
}
