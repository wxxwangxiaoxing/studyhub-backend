package com.studyhub.app.dto.ai;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

@Data
public class FeedbackRequest {

    @Min(value = 0, message = "反馈值仅支持 0/1/2")
    @Max(value = 2, message = "反馈值仅支持 0/1/2")
    private int feedback;
}
