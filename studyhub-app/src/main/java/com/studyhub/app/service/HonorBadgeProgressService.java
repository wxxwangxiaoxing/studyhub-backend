package com.studyhub.app.service;

import com.studyhub.common.constant.GrowthConstants;
import com.studyhub.domain.enums.NotificationCategory;
import com.studyhub.domain.model.HonorBadgeDef;
import com.studyhub.domain.model.UserHonorBadge;
import com.studyhub.domain.port.UserGrowthRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class HonorBadgeProgressService {

    private final UserGrowthRepository repository;
    private final NotificationService notificationService;

    /** 按用户串行重算当前进度，从已有业务数据补齐尚未写入的成就。 */
    @Transactional(rollbackFor = Exception.class)
    public void refresh(Long userId) {
        refresh(userId, false);
    }

    @Transactional(rollbackFor = Exception.class)
    public void refresh(Long userId, boolean topicPinnedByAnotherUser) {
        if (userId == null || !repository.lockBadgeOwner(userId)) {
            return;
        }
        var definitions = repository.listAllBadgeDefs();
        if (definitions.isEmpty()) {
            return;
        }
        Map<String, UserHonorBadge> badges = repository.listUserBadges(userId).stream()
                .collect(Collectors.toMap(UserHonorBadge::getBadgeCode, Function.identity()));
        Map<String, Number> counts = repository.countHonorActivity(userId);
        for (HonorBadgeDef definition : definitions) {
            String code = definition.getCode();
            UserHonorBadge badge = badges.get(code);
            if (Boolean.TRUE.equals(definition.getIsManual())
                    || (badge != null && Boolean.TRUE.equals(badge.getIsUnlocked()))) {
                continue;
            }
            Number count = counts.get(GrowthConstants.BADGE_FIRST_DOC.equals(code)
                    ? GrowthConstants.BADGE_PROLIFIC_AUTHOR : code);
            if (topicPinnedByAnotherUser && GrowthConstants.BADGE_ESSENCE_CREATOR.equals(code)) {
                count = 1;
            }
            if (count == null) {
                continue;
            }
            int target = definition.getTargetValue();
            int current = (int) Math.min(count.longValue(), target);
            if (current >= target) {
                repository.upsertUserBadgeUnlock(userId, code, target, LocalDateTime.now());
                notificationService.sendNotification(userId, null, NotificationCategory.HONOR,
                        GrowthConstants.EVENT_BADGE_GRANTED, "恭喜你获得荣誉徽章「" + definition.getName() + "」",
                        definition.getDescription(), "/profile", "BADGE:" + code);
            } else if (current != (badge == null ? 0 : badge.getCurrentValue())) {
                repository.saveBadgeProgress(userId, code, current);
            }
        }
    }
}
