package com.studyhub.app.dto.dict;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class SaveDictItemRequest {

    @NotBlank(message = "字典标签不能为空")
    @Size(max = 100, message = "字典标签长度不能超过 100")
    private String dictLabel;

    @Min(value = 0, message = "排序号不能为负数")
    private Integer dictSort = 0;

    @Size(max = 64, message = "样式类长度不能超过 64")
    private String cssClass = "";

    private Boolean isDefault = false;

    @Min(value = 0, message = "状态值无效")
    @Max(value = 1, message = "状态值无效")
    private Integer status = 0;

    @Size(max = 255, message = "备注长度不能超过 255")
    private String remark = "";
}
