package com.studyhub.app.dto.growth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatorStatusVO {

    private String currentRole;
    private boolean authorOrAdmin;
    private int publishedDocCount;
    private int totalLikes;
    private int requiredDocs;
    private int requiredLikes;
    private boolean eligibleForAutoUpgrade;
    private CreatorApplicationVO latestApplication;
}
