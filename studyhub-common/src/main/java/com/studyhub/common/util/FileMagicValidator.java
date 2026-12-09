package com.studyhub.common.util;

import com.studyhub.common.constant.AttachmentConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;

import java.nio.file.Paths;
import java.util.Locale;

/**
 * 文件扩展名白名单与文件头魔数（Magic Bytes）安全校验工具。
 */
public final class FileMagicValidator {

    private FileMagicValidator() {
    }

    public static String extractAllowedExtension(String filename) {
        if (filename == null || filename.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_EXT_NOT_ALLOWED);
        }
        String base = Paths.get(filename).getFileName().toString().toLowerCase(Locale.ROOT);
        if (base.endsWith(".tar.gz")) {
            return "tar.gz";
        }
        int idx = base.lastIndexOf('.');
        if (idx < 0 || idx == base.length() - 1) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_EXT_NOT_ALLOWED);
        }
        String ext = base.substring(idx + 1);
        if (!AttachmentConstants.ALLOWED_EXTENSIONS.contains(ext)) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_EXT_NOT_ALLOWED);
        }
        return ext;
    }

    public static void validateMagicBytes(String ext, byte[] header) {
        if (header == null || header.length < 2) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_MAGIC_MISMATCH);
        }
        boolean valid = switch (ext) {
            case "png" -> header.length >= 4
                    && (header[0] & 0xFF) == 0x89
                    && header[1] == 0x50
                    && header[2] == 0x4E
                    && header[3] == 0x47;
            case "jpg", "jpeg" -> header.length >= 3
                    && (header[0] & 0xFF) == 0xFF
                    && (header[1] & 0xFF) == 0xD8
                    && (header[2] & 0xFF) == 0xFF;
            case "webp" -> header.length >= 12
                    && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
            case "pdf" -> header.length >= 5
                    && header[0] == '%' && header[1] == 'P' && header[2] == 'D' && header[3] == 'F' && header[4] == '-';
            case "zip" -> header.length >= 4
                    && header[0] == 'P' && header[1] == 'K'
                    && ((header[2] == 0x03 && header[3] == 0x04) || (header[2] == 0x05 && header[3] == 0x06));
            case "tar.gz", "tgz" -> (header[0] & 0xFF) == 0x1F && (header[1] & 0xFF) == 0x8B;
            case "7z" -> header.length >= 6
                    && header[0] == 0x37 && header[1] == 0x7A
                    && (header[2] & 0xFF) == 0xBC && (header[3] & 0xFF) == 0xAF
                    && header[4] == 0x27 && header[5] == 0x1C;
            default -> false;
        };

        if (!valid) {
            throw new BizException(ErrorCode.BAD_REQUEST, AttachmentConstants.MSG_MAGIC_MISMATCH);
        }
    }
}
