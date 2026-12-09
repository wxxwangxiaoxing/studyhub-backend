package com.studyhub.app.dto.portal;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PortalToolVO {

    private String id;
    private String name;
    private String category;
    private String tag;
    private String description;
    private String url;
    private Boolean enabled;
    private Boolean isCustom;
    private Boolean isPinned;
    private Integer sortOrder;
}
