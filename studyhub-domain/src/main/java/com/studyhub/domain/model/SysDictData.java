package com.studyhub.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SysDictData {

    private Long id;
    private String dictType;
    private Integer dictSort;
    private String dictLabel;
    private Integer dictValue;
    private String cssClass;
    private Boolean isDefault;
    private Integer status;
    private String remark;
    private LocalDateTime createdAt;
}
