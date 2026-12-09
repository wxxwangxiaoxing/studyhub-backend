package com.studyhub.app.dto.ai;

import lombok.Builder;
import lombok.Data;

import com.studyhub.domain.port.AiGatewayClient.AiUsage;

import java.util.List;

@Data
@Builder
public class OrganizeDocumentVO {

    private String suggestedTitle;
    private String suggestedSummary;
    private String suggestedCategory;
    private List<String> suggestedTags;
    private String contentMd;
    private AiUsage usage;
}
