package com.studyhub.app.controller;

import com.studyhub.app.dto.attachment.AttachmentAccessVO;
import com.studyhub.app.dto.attachment.AttachmentVO;
import com.studyhub.app.dto.attachment.ChunkUploadResponse;
import com.studyhub.app.dto.attachment.InitUploadRequest;
import com.studyhub.app.dto.attachment.InitUploadResponse;
import com.studyhub.app.dto.attachment.UploadImagesResponse;
import com.studyhub.app.dto.attachment.UploadStatusResponse;
import com.studyhub.app.service.AttachmentDownloadTicketService;
import com.studyhub.app.service.AttachmentService;
import com.studyhub.common.api.Result;
import com.studyhub.common.constant.AttachmentConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 附件安全上传、在线预览与 HTTP 206 断点续传下载接口。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AttachmentController {

    private final AttachmentService attachmentService;
    private final AttachmentDownloadTicketService downloadTickets;

    @PostMapping(value = "/uploads/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<UploadImagesResponse> uploadImages(@AuthenticationPrincipal AuthenticatedUser principal,
                                                     @RequestPart("files") MultipartFile[] files,
                                                     @RequestParam String docId) {
        return Result.ok(attachmentService.uploadInlineImages(principal, files, docId));
    }

    @PostMapping("/uploads/init")
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<InitUploadResponse> initUpload(@AuthenticationPrincipal AuthenticatedUser principal,
                                                 @Valid @RequestBody InitUploadRequest request,
                                                 @RequestHeader(value = "Idempotency-Key", required = false)
                                                 String idempotencyKey) {
        return Result.ok(attachmentService.initChunkUpload(principal, request, idempotencyKey));
    }

    @PutMapping("/uploads/{uploadId}/chunks/{chunkIndex}")
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<ChunkUploadResponse> uploadChunk(@AuthenticationPrincipal AuthenticatedUser principal,
                                                   @PathVariable String uploadId,
                                                   @PathVariable int chunkIndex,
                                                   @RequestPart(value = "chunk", required = false) MultipartFile chunkFile,
                                                   @RequestHeader(value = "X-Chunk-SHA256", required = false)
                                                   String chunkSha256,
                                                   HttpServletRequest request) throws IOException {
        InputStream stream = chunkFile != null ? chunkFile.getInputStream() : request.getInputStream();
        return Result.ok(attachmentService.uploadChunk(principal, uploadId, chunkIndex, stream, chunkSha256));
    }

    @GetMapping("/uploads/{uploadId}/status")
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<UploadStatusResponse> uploadStatus(@AuthenticationPrincipal AuthenticatedUser principal,
                                                     @PathVariable String uploadId) {
        return Result.ok(attachmentService.getUploadStatus(principal, uploadId));
    }

    @PostMapping("/uploads/{uploadId}/complete")
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<AttachmentVO> completeUpload(@AuthenticationPrincipal AuthenticatedUser principal,
                                               @PathVariable String uploadId) {
        return Result.ok(attachmentService.completeChunkUpload(principal, uploadId));
    }

    @DeleteMapping("/uploads/{uploadId}")
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<Void> cancelUpload(@AuthenticationPrincipal AuthenticatedUser principal,
                                     @PathVariable String uploadId) {
        attachmentService.cancelUpload(principal, uploadId);
        return Result.ok();
    }

    @GetMapping("/attachments/{attId}/preview")
    public ResponseEntity<InputStreamResource> preview(@PathVariable String attId,
                                                       @AuthenticationPrincipal AuthenticatedUser principal) {
        AttachmentAccessVO att = attachmentService.getForPreview(attId, principal);
        InputStreamResource resource = new InputStreamResource(attachmentService.openStream(att.getObjectKey()));

        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl("no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(att.getFileName(), StandardCharsets.UTF_8)
                .build());
        headers.setContentLength(att.getSizeBytes());

        return ResponseEntity.ok()
                .headers(headers)
                .contentType(MediaType.parseMediaType(att.getMimeType()))
                .body(resource);
    }

    /** 校验登录和附件访问权限，为浏览器下载签发短期 Cookie。 */
    @PostMapping("/attachments/{attId}/download-ticket")
    @Operation(summary = "申请附件下载凭证", description = "使用 Access Token 申请单附件下载 Cookie，最长有效 15 分钟。")
    public ResponseEntity<Result<Void>> issueDownloadTicket(@PathVariable String attId,
            @AuthenticationPrincipal AuthenticatedUser principal) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, downloadTickets.issue(attId, principal).toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(Result.ok());
    }

    /** 复核附件权限后流式传输完整内容或请求的字节范围。 */
    @GetMapping("/attachments/{attId}/download")
    public ResponseEntity<InputStreamResource> download(
            @PathVariable String attId,
            @AuthenticationPrincipal AuthenticatedUser principal,
            @CookieValue(value = AttachmentDownloadTicketService.COOKIE_NAME, required = false) String ticket,
            @RequestHeader(value = HttpHeaders.RANGE, required = false) String rangeHeader,
            @RequestHeader(value = HttpHeaders.IF_RANGE, required = false) String ifRange) {
        AuthenticatedUser downloader = principal == null && ticket != null
                ? downloadTickets.resolveUser(attId, ticket) : principal;
        AttachmentAccessVO att = attachmentService.getForDownload(attId, downloader);
        long totalSize = att.getSizeBytes();

        HttpHeaders headers = new HttpHeaders();
        headers.setCacheControl("no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set(HttpHeaders.ACCEPT_RANGES, "bytes");
        String sha256 = att.getSha256();
        String etag = sha256 != null && sha256.matches("[0-9a-fA-F]{64}") ? "\"" + sha256 + "\"" : null;
        if (etag != null) {
            headers.setETag(etag);
        }
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(att.getFileName(), StandardCharsets.UTF_8)
                .build());

        if (rangeHeader == null || rangeHeader.isBlank() || (ifRange != null && !ifRange.equals(etag))) {
            attachmentService.recordDownload(attId);
            headers.setContentLength(totalSize);
            return ResponseEntity.ok()
                    .headers(headers)
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .body(new InputStreamResource(attachmentService.openStream(att.getObjectKey())));
        }

        long[] range = parseByteRange(rangeHeader, totalSize);
        long start = range[0];
        long end = range[1];
        long contentLength = end - start + 1;

        if (start == 0) {
            attachmentService.recordDownload(attId);
        }

        headers.set(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + totalSize);
        headers.setContentLength(contentLength);

        return ResponseEntity.status(HttpStatus.PARTIAL_CONTENT)
                .headers(headers)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(new InputStreamResource(attachmentService.openRangeStream(att.getObjectKey(), start, contentLength)));
    }

    @DeleteMapping("/attachments/{attId}")
    @PreAuthorize(RolePolicy.HAS_AUTHOR_OR_ADMIN)
    public Result<Void> deleteAttachment(@PathVariable String attId,
                                         @AuthenticationPrincipal AuthenticatedUser principal) {
        attachmentService.deleteAttachment(attId, principal);
        return Result.ok();
    }

    private long[] parseByteRange(String rangeHeader, long totalSize) {
        if (!rangeHeader.startsWith("bytes=")) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_INVALID_RANGE);
        }
        String spec = rangeHeader.substring("bytes=".length()).trim();
        int dashIdx = spec.indexOf('-');
        if (dashIdx < 0 || spec.contains(",")) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_INVALID_RANGE);
        }
        String startPart = spec.substring(0, dashIdx).trim();
        String endPart = spec.substring(dashIdx + 1).trim();

        try {
            long start;
            long end;
            if (startPart.isEmpty()) {
                long suffixLen = Long.parseLong(endPart);
                if (suffixLen <= 0) {
                    throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_INVALID_RANGE);
                }
                start = Math.max(0L, totalSize - suffixLen);
                end = totalSize - 1;
            } else {
                start = Long.parseLong(startPart);
                end = endPart.isEmpty() ? totalSize - 1 : Math.min(totalSize - 1, Long.parseLong(endPart));
            }
            if (start < 0 || start > end || start >= totalSize) {
                throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_INVALID_RANGE);
            }
            return new long[]{start, end};
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_INVALID_RANGE);
        }
    }
}
