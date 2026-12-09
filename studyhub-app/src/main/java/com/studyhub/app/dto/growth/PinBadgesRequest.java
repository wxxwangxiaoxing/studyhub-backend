package com.studyhub.app.dto.growth;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class PinBadgesRequest {

    @Size(max = 3, message = "最多只能置顶佩戴 3 枚荣誉徽章")
    private List<String> badgeCodes;
}
