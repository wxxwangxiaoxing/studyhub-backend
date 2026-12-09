package com.studyhub.app.dto.admin;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AdminOfficialToolVO {
    private String id;
    private String name;
    private String category;
    private String tag;
    private String url;
    private Boolean isActive;
    private Boolean enabled;
    private Integer sortOrder;
}
