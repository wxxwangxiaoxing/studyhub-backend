package com.studyhub.app.dto.portal;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class PortalToolsResponse {

    private List<String> pinnedToolIds;
    private List<PortalToolVO> items;
}
