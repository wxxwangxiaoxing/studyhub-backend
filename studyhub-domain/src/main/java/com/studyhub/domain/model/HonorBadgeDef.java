package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HonorBadgeDef {

    private String code;
    private String name;
    private String description;
    private String category;
    private Integer tier;
    private String imagePath;
    private Integer targetValue;
    private Boolean isManual;
}
