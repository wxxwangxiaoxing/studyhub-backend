package com.studyhub.infra.mapper;

import com.studyhub.domain.model.DocAttachment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface DocAttachmentMapper {

    DocAttachment selectById(@Param("id") String id);

    DocAttachment selectByDocIdAndSha256(@Param("docId") String docId, @Param("sha256") String sha256,
                                        @Param("ext") String ext);

    List<DocAttachment> selectByDocId(@Param("docId") String docId);

    void insert(DocAttachment attachment);

    int insertIgnore(DocAttachment attachment);

    void incrementDownloadCount(@Param("id") String id);

    int deleteById(@Param("id") String id);

    int deleteByDocId(@Param("docId") String docId);
}
