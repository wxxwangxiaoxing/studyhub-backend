package com.studyhub.domain.port;

import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.domain.model.SysAnnouncement;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AnnouncementRepository {

    List<SysAnnouncement> listActive();

    PageResult<SysAnnouncement> pageAll(String keyword, PageQuery query);

    Optional<SysAnnouncement> findById(Long id);

    List<SysAnnouncement> lockActive();

    void deactivateOthers(Long excludeId, Long updatedBy, LocalDateTime updatedAt);

    void insert(SysAnnouncement announcement);

    void update(SysAnnouncement announcement);
}
