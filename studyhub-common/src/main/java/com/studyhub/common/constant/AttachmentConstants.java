package com.studyhub.common.constant;

import java.util.Set;

/**
 * 附件上传、安全校验与断点续传下载常量。
 */
public final class AttachmentConstants {

    private AttachmentConstants() {
    }

    public static final int CHUNK_SIZE_BYTES = 5 * 1024 * 1024;
    public static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    public static final long MAX_PDF_BYTES = 20L * 1024 * 1024;
    public static final long MAX_ARCHIVE_BYTES = 2L * 1024 * 1024 * 1024;

    public static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "webp");
    public static final Set<String> PDF_EXTENSIONS = Set.of("pdf");
    public static final Set<String> ARCHIVE_EXTENSIONS = Set.of("zip", "tar.gz", "tgz", "7z");
    public static final Set<String> ALLOWED_EXTENSIONS = Set.of(
            "png", "jpg", "jpeg", "webp", "pdf", "zip", "tar.gz", "tgz", "7z"
    );

    public static final String MSG_ATT_NOT_FOUND = "附件不存在";
    public static final String MSG_EXT_NOT_ALLOWED = "不支持或被禁止的文件类型";
    public static final String MSG_SIZE_EXCEEDED = "文件大小超出限制";
    public static final String MSG_MAGIC_MISMATCH = "文件内容与扩展名不匹配，已拒绝落盘";
    public static final String MSG_UPLOAD_SESSION_NOT_FOUND = "上传会话不存在或已过期";
    public static final String MSG_UPLOAD_SESSION_GONE = "上传会话已过期或已取消";
    public static final String MSG_CHUNKS_INCOMPLETE = "分片尚未全部上传完成";
    public static final String MSG_CHUNK_CHECKSUM_MISMATCH = "分片 SHA-256 校验失败";
    public static final String MSG_CHUNK_SIZE_MISMATCH = "分片大小与初始化记录不符";
    public static final String MSG_SHA256_MISMATCH = "合并后文件 SHA-256 校验失败";
    public static final String MSG_PREVIEW_NOT_SUPPORTED = "该附件类型不支持在线预览，请下载后查看";
    public static final String MSG_DOWNLOAD_AUTH_REQUIRED = "下载该压缩包附件请先登录";
    public static final String MSG_INVALID_RANGE = "无效的 Range 请求头";
}
