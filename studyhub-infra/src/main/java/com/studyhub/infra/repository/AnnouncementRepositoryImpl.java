package com.studyhub.infra.repository;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.SysAnnouncement;
import com.studyhub.domain.port.AnnouncementRepository;
import com.studyhub.infra.mapper.SysAnnouncementMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class AnnouncementRepositoryImpl implements AnnouncementRepository {

    private final SysAnnouncementMapper sysAnnouncementMapper;

    @Override
    public List<SysAnnouncement> listActive() {
        return sysAnnouncementMapper.selectActive();
    }

    @Override
    public PageResult<SysAnnouncement> pageAll(String keyword, PageQuery query) {
        String literal = keyword == null ? null : keyword.trim().replace("!", "!!").replace("%", "!%").replace("_", "!_");
        long total = sysAnnouncementMapper.countAll(literal);
        if (total == 0) {
            return PageResult.empty(query);
        }
        return PageResult.of(sysAnnouncementMapper.selectAll(literal, query.getOffset(), query.clampSize()), total, query);
    }

    @Override
    public Optional<SysAnnouncement> findById(Long id) {
        return Optional.ofNullable(sysAnnouncementMapper.selectById(id));
    }

    @Override
    public List<SysAnnouncement> lockActive() {
        return sysAnnouncementMapper.lockActive();
    }

    @Override
    public void deactivateOthers(Long excludeId, Long updatedBy, LocalDateTime updatedAt) {
        sysAnnouncementMapper.deactivateOthers(excludeId, updatedBy, updatedAt);
    }

    @Override
    public void insert(SysAnnouncement announcement) {
        sysAnnouncementMapper.insert(announcement);
    }

    @Override
    public void update(SysAnnouncement announcement) {
        sysAnnouncementMapper.update(announcement);
    }
}
