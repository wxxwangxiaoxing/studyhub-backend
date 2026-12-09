package com.studyhub.app.dto.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class UpdateHotNewsSourceRequest {
    @NotNull
    private Boolean enabled;
    @NotNull
    @Min(1)
    @Max(1440)
    private Integer intervalMinutes;
}
