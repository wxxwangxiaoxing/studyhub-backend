package com.studyhub.app.dto.growth;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class CheckinVO {

    private boolean checkedInToday;
    private int streakDays;
    private boolean alreadyCheckedIn;
}
