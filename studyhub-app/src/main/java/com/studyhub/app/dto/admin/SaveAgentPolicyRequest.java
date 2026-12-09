package com.studyhub.app.dto.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveAgentPolicyRequest {
    @NotBlank
    @Size(max = 100)
    private String modelName;
    @NotNull
    @Min(1)
    @Max(100)
    private Integer maxBatchItems;
    @NotNull
    private Boolean autoTranslateZh;
    @NotNull
    private Boolean autoCirclePrompt;
    @Size(max = 2000)
    private String blockedKeywords;
}
