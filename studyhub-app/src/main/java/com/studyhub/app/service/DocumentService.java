package com.studyhub.app.service;

import com.studyhub.app.dto.doc.DocumentDetailVO;
import com.studyhub.app.dto.doc.DocumentListItemVO;
import com.studyhub.app.dto.doc.DocumentQueryRequest;
import com.studyhub.app.dto.doc.DocumentRevisionDetailVO;
import com.studyhub.app.dto.doc.DocumentRevisionSummaryVO;
import com.studyhub.app.dto.doc.ReactionStateVO;
import com.studyhub.app.dto.doc.SaveDocumentRequest;
import com.studyhub.common.api.PageQuery;
import com.studyhub.common.api.PageResult;
import com.studyhub.common.auth.AuthenticatedUser;

/**
 * 知识库文档与互动服务接口。
 */
public interface DocumentService {

    PageResult<DocumentListItemVO> listDocuments(DocumentQueryRequest query, AuthenticatedUser currentUser);

    PageResult<DocumentListItemVO> listMyDrafts(Long userId, PageQuery pageQuery);

    DocumentDetailVO getDocumentDetail(String docId, AuthenticatedUser currentUser);

    DocumentDetailVO createDocument(AuthenticatedUser principal, SaveDocumentRequest request);

    DocumentDetailVO updateDocument(AuthenticatedUser principal, String docId, SaveDocumentRequest request);

    /** 分页读取作者或管理员有权查看的历史快照。 */
    PageResult<DocumentRevisionSummaryVO> listRevisions(AuthenticatedUser principal, String docId, PageQuery query);
    /** 读取指定文档及版本号对应的历史内容。 */
    DocumentRevisionDetailVO getRevision(AuthenticatedUser principal, String docId, long revision);
    /** 将快照恢复为当前操作用户的独立草稿。 */
    DocumentDetailVO restoreRevision(AuthenticatedUser principal, String docId, long revision);
    void deleteDocument(AuthenticatedUser principal, String docId);

    ReactionStateVO likeDocument(Long userId, String docId);

    ReactionStateVO unlikeDocument(Long userId, String docId);

    ReactionStateVO saveDocument(Long userId, String docId);

    ReactionStateVO unsaveDocument(Long userId, String docId);
}
