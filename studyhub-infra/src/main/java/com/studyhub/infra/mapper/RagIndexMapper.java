package com.studyhub.infra.mapper;

import com.studyhub.domain.port.RagIndexRepository.RagTask;
import com.studyhub.domain.port.RagIndexRepository.SyncedRevision;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface RagIndexMapper {

    void enqueue(@Param("id") String documentId, @Param("revision") long revision);

    void enqueueDeletion(@Param("id") String documentId, @Param("revision") long revision);

    List<String> selectDueIds(@Param("limit") int limit);

    List<RagTask> selectDueCandidates(@Param("limit") int limit);

    int claim(@Param("id") String documentId,
              @Param("revision") long revision,
              @Param("claimToken") String claimToken,
              @Param("leaseSeconds") int leaseSeconds);

    RagTask selectClaimed(@Param("id") String documentId, @Param("claimToken") String claimToken);

    RagTask selectPending(@Param("id") String documentId);

    int markSynced(@Param("id") String documentId,
                   @Param("revision") long revision,
                   @Param("claimToken") String claimToken);

    int markDeleted(@Param("id") String documentId,
                    @Param("revision") long revision,
                    @Param("claimToken") String claimToken);

    void postpone(@Param("id") String documentId,
                  @Param("revision") long revision,
                  @Param("claimToken") String claimToken,
                  @Param("delay") int delay,
                  @Param("error") String error);

    int countSynced(@Param("id") String documentId, @Param("revision") long revision);

    void setDocumentIndexed(@Param("id") String documentId, @Param("revision") long revision);

    void clearDocumentIndexed(@Param("id") String documentId);

    List<SyncedRevision> selectPublicRevisions(@Param("ids") List<String> documentIds);

    List<String> selectKnownDocumentIds(@Param("afterId") String afterId, @Param("limit") int limit);
}
