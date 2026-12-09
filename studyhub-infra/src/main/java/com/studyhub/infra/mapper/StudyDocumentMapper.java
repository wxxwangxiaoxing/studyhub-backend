package com.studyhub.infra.mapper;

import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.port.RagIndexRepository.SyncedRevision;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface StudyDocumentMapper {

    long countDocuments(@Param("category") String category,
                        @Param("keyword") String keyword,
                        @Param("status") Integer status,
                        @Param("authorId") Long authorId,
                        @Param("semanticMatches") List<SyncedRevision> semanticMatches);

    List<StudyDocument> selectDocuments(@Param("category") String category,
                                        @Param("keyword") String keyword,
                                        @Param("status") Integer status,
                                        @Param("authorId") Long authorId,
                                        @Param("semanticMatches") List<SyncedRevision> semanticMatches,
                                        @Param("sortColumn") String sortColumn,
                                        @Param("asc") boolean asc,
                                        @Param("offset") int offset,
                                        @Param("limit") int limit);

    StudyDocument selectById(@Param("id") String id);

    StudyDocument selectByIdForUpdate(@Param("id") String id);

    StudyDocument selectIncludingTrashedForUpdate(@Param("id") String id);

    void insert(StudyDocument document);

    void update(StudyDocument document);

    int updateAiSummaryIfCurrent(@Param("id") String id, @Param("expectedVersion") long expectedVersion,
                                 @Param("summary") String summary);

    void updateStatus(@Param("id") String id, @Param("status") int status);

    int updateStatusIfCurrent(@Param("id") String id, @Param("expectedStatus") int expectedStatus,
                              @Param("status") int status);

    void deleteById(@Param("id") String id);

    void incrementViewCount(@Param("id") String id);

    void adjustCommentCount(@Param("id") String id, @Param("delta") int delta);

    void adjustLikeCount(@Param("id") String id, @Param("delta") int delta);
}
