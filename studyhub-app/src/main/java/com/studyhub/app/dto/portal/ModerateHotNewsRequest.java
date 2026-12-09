package com.studyhub.app.dto.portal;

import lombok.Data;

@Data
public class ModerateHotNewsRequest {

    private Boolean isPinned;
    private Boolean isBlocked;
}
