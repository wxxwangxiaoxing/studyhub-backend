package com.studyhub.app.dto.dict;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DictItemVO {

    private Long id;
    private String dictType;
    private Integer dictSort;
    private String dictLabel;
    private Integer dictValue;
    private String cssClass;
    private Boolean isDefault;
    private Integer status;
    private String remark;
}
