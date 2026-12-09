package com.studyhub.infra.mapper;

import com.studyhub.domain.model.DocumentRevision;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DocumentRevisionMapper {
    int capture(@Param("documentId") String documentId, @Param("editorId") Long editorId,
                @Param("origin") String origin);

    long count(@Param("documentId") String documentId);

    List<DocumentRevision> page(@Param("documentId") String documentId, @Param("offset") int offset,
                                @Param("limit") int limit);

    DocumentRevision find(@Param("documentId") String documentId, @Param("revision") long revision);

    void deleteByDocumentId(@Param("documentId") String documentId);
}
