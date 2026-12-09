package com.studyhub.infra.repository;

import com.studyhub.domain.model.DocAttachment;
import com.studyhub.domain.port.AttachmentRepository;
import com.studyhub.infra.mapper.DocAttachmentMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class AttachmentRepositoryImpl implements AttachmentRepository {

    private final DocAttachmentMapper docAttachmentMapper;

    @Override
    public Optional<DocAttachment> findById(String id) {
        return Optional.ofNullable(docAttachmentMapper.selectById(id));
    }

    @Override
    public Optional<DocAttachment> findByDocIdAndSha256(String docId, String sha256, String ext) {
        return Optional.ofNullable(docAttachmentMapper.selectByDocIdAndSha256(docId, sha256, ext));
    }

    @Override
    public List<DocAttachment> findByDocId(String docId) {
        return docAttachmentMapper.selectByDocId(docId);
    }

    @Override
    public void insert(DocAttachment attachment) {
        docAttachmentMapper.insert(attachment);
    }

    @Override
    public boolean insertIfAbsent(DocAttachment attachment) {
        return docAttachmentMapper.insertIgnore(attachment) > 0;
    }

    @Override
    public void incrementDownloadCount(String id) {
        docAttachmentMapper.incrementDownloadCount(id);
    }

    @Override
    public int deleteById(String id) {
        return docAttachmentMapper.deleteById(id);
    }

    @Override
    public void deleteByDocId(String docId) {
        docAttachmentMapper.deleteByDocId(docId);
    }
}
