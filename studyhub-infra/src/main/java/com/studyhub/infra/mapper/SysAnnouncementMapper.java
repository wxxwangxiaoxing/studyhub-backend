package com.studyhub.infra.mapper;

import com.studyhub.domain.model.SysAnnouncement;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface SysAnnouncementMapper {

    List<SysAnnouncement> selectActive();

    long countAll(@Param("keyword") String keyword);

    List<SysAnnouncement> selectAll(@Param("keyword") String keyword,
                                    @Param("offset") int offset, @Param("limit") int limit);

    SysAnnouncement selectById(@Param("id") Long id);

    List<SysAnnouncement> lockActive();

    int deactivateOthers(@Param("excludeId") Long excludeId, @Param("updatedBy") Long updatedBy,
                         @Param("updatedAt") java.time.LocalDateTime updatedAt);

    void insert(SysAnnouncement announcement);

    int update(SysAnnouncement announcement);
}
