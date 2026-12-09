package com.studyhub.infra.mapper;

import com.studyhub.domain.model.AsyncTask;
import org.apache.ibatis.annotations.Param;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface AsyncTaskMapper {

    int insertIgnore(AsyncTask task);

    AsyncTask selectById(@Param("id") String id);

    AsyncTask selectByCreatorTypeAndIdempotencyKey(@Param("createdBy") Long createdBy,
                                                   @Param("type") String type,
                                                   @Param("idempotencyKey") String idempotencyKey);

    List<String> selectDueIds(@Param("limit") int limit);

    int claim(@Param("id") String id,
              @Param("claimToken") String claimToken,
              @Param("leaseSeconds") int leaseSeconds);

    AsyncTask selectClaimed(@Param("id") String id, @Param("claimToken") String claimToken);

    int updateProgress(@Param("id") String id,
                       @Param("claimToken") String claimToken,
                       @Param("progress") int progress);

    int succeed(@Param("id") String id,
                @Param("claimToken") String claimToken,
                @Param("resultJson") String resultJson);

    int fail(@Param("id") String id,
             @Param("claimToken") String claimToken,
             @Param("retryDelaySeconds") int retryDelaySeconds,
             @Param("errorCode") String errorCode,
             @Param("errorMessage") String errorMessage);

    List<Map<String, Object>> countByStatus();
}
