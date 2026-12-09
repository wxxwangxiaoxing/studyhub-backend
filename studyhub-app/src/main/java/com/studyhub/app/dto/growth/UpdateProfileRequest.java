package com.studyhub.app.dto.growth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record UpdateProfileRequest(
        @NotBlank @Size(max = 32) String displayName,
        @NotNull @Size(max = 255) String avatar,
        @NotNull @Size(max = 50) String title,
        @NotNull @Size(max = 300) String bio,
        @NotNull @Size(max = 8) List<@NotBlank @Size(max = 50) String> interests
) {}
