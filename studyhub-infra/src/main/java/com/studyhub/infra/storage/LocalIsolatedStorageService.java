package com.studyhub.infra.storage;

import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.port.StorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Local isolated disk storage with path traversal protection and UUID naming.
 */
@Service
public class LocalIsolatedStorageService implements StorageService {

    private static final String CHUNKS_DIR = "_chunks";
    private static final String MERGING_DIR = "_merging";
    private final Path rootDir;

    public LocalIsolatedStorageService(@Value("${studyhub.storage.local-dir:./storage/uploads}") String localDir) {
        this.rootDir = Paths.get(localDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.rootDir);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to initialize storage directory: " + this.rootDir, e);
        }
    }

    @Override
    public String store(InputStream content, String originalFilename, String contentType) {
        String ext = extractSafeExtension(originalFilename);
        String objectKey = UUID.randomUUID() + (ext.isEmpty() ? "" : "." + ext);
        Path target = resolveSafePath(objectKey);
        try {
            Files.copy(content, target, StandardCopyOption.REPLACE_EXISTING);
            return objectKey;
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to store uploaded file");
        }
    }

    @Override
    public InputStream load(String objectKey) {
        Path target = resolveExistingFile(objectKey);
        try {
            return Files.newInputStream(target);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to read file");
        }
    }

    @Override
    public InputStream loadRange(String objectKey, long offset, long length) {
        Path target = resolveExistingFile(objectKey);
        try {
            SeekableByteChannel channel = Files.newByteChannel(target, StandardOpenOption.READ);
            channel.position(offset);
            return new BoundedChannelInputStream(channel, length);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to read file range");
        }
    }

    @Override
    public byte[] readHeader(String objectKey, int maxBytes) {
        Path target = resolveExistingFile(objectKey);
        try (InputStream in = Files.newInputStream(target)) {
            return in.readNBytes(maxBytes);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to inspect file header");
        }
    }

    @Override
    public long size(String objectKey) {
        Path target = resolveExistingFile(objectKey);
        try {
            return Files.size(target);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to read file size");
        }
    }

    @Override
    public void delete(String objectKey) {
        Path target = resolveSafePath(objectKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to delete file");
        }
    }

    @Override
    public String storeChunk(String uploadId, int chunkIndex, InputStream content) {
        if (chunkIndex < 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Invalid chunk index");
        }
        Path chunkDir = resolveChunkDir(uploadId);
        Path temporary = null;
        try {
            Files.createDirectories(chunkDir);
            Path chunkFile = chunkDir.resolve(String.valueOf(chunkIndex)).normalize();
            if (!chunkFile.startsWith(chunkDir)) {
                throw new BizException(ErrorCode.FORBIDDEN, "Invalid chunk path");
            }
            temporary = Files.createTempFile(chunkDir, "chunk-", ".tmp");
            Files.copy(content, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary, chunkFile, StandardCopyOption.REPLACE_EXISTING);
            return toObjectKey(chunkFile);
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to store upload chunk");
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // Incomplete fragments are ignored by listChunks and removed when the upload completes.
                }
            }
        }
    }

    @Override
    public void deleteChunk(String uploadId, int chunkIndex) {
        if (chunkIndex < 0) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Invalid chunk index");
        }
        Path chunkDir = resolveChunkDir(uploadId);
        delete(chunkDir.resolve(String.valueOf(chunkIndex)).normalize().toString());
    }

    @Override
    public void cleanupUpload(String uploadId) {
        cleanupChunkDir(resolveChunkDir(uploadId));
    }

    @Override
    public List<String> listUploadIds() {
        Path chunksRoot = this.rootDir.resolve(CHUNKS_DIR).normalize();
        if (!Files.exists(chunksRoot) || !Files.isDirectory(chunksRoot)) {
            return Collections.emptyList();
        }
        try (Stream<Path> stream = Files.list(chunksRoot)) {
            return stream.filter(Files::isDirectory)
                    .map(path -> path.getFileName().toString())
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to list upload staging directories");
        }
    }

    @Override
    public List<Integer> listChunks(String uploadId) {
        Path chunkDir = resolveChunkDir(uploadId);
        if (!Files.exists(chunkDir) || !Files.isDirectory(chunkDir)) {
            return Collections.emptyList();
        }
        try (Stream<Path> stream = Files.list(chunkDir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.matches("\\d+"))
                    .map(Integer::parseInt)
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to list upload chunks");
        }
    }

    @Override
    public MergedObject mergeChunks(String uploadId, int totalChunks, String targetExt) {
        Path chunkDir = resolveChunkDir(uploadId);
        String temporaryName = UUID.randomUUID() + ".part";
        Path mergingDir = this.rootDir.resolve(MERGING_DIR).normalize();
        Path target = mergingDir.resolve(temporaryName).normalize();
        if (!target.startsWith(mergingDir)) {
            throw new BizException(ErrorCode.FORBIDDEN, "Invalid merge path");
        }

        try {
            Files.createDirectories(mergingDir);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long totalBytes = 0L;
            byte[] buffer = new byte[8192];

            try (OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW)) {
                for (int i = 0; i < totalChunks; i++) {
                    Path chunkFile = chunkDir.resolve(String.valueOf(i)).normalize();
                    if (!chunkFile.startsWith(chunkDir) || !Files.exists(chunkFile) || !Files.isRegularFile(chunkFile)) {
                        throw new BizException(ErrorCode.BAD_REQUEST, "Missing chunk: " + i);
                    }
                    try (InputStream in = Files.newInputStream(chunkFile)) {
                        int read;
                        while ((read = in.read(buffer)) != -1) {
                            out.write(buffer, 0, read);
                            digest.update(buffer, 0, read);
                            totalBytes += read;
                        }
                    }
                }
            }

            String sha256 = HexFormat.of().formatHex(digest.digest());
            return new MergedObject(toObjectKey(target), sha256, totalBytes);
        } catch (BizException ex) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
            }
            throw ex;
        } catch (IOException | NoSuchAlgorithmException e) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
            }
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to merge uploaded chunks");
        }
    }

    @Override
    public String promoteMergedObject(String temporaryObjectKey, String targetExt) {
        Path source = resolveExistingFile(temporaryObjectKey);
        Path mergingRoot = this.rootDir.resolve(MERGING_DIR).normalize();
        if (!source.startsWith(mergingRoot)) {
            throw new BizException(ErrorCode.FORBIDDEN, "Invalid temporary merge object");
        }
        String cleanExt = targetExt == null ? "" : targetExt.replaceAll("[^a-zA-Z0-9.]", "").toLowerCase();
        String objectKey = UUID.randomUUID() + (cleanExt.isEmpty() ? "" : "." + cleanExt);
        Path target = resolveSafePath(objectKey);
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return objectKey;
        } catch (AtomicMoveNotSupportedException ex) {
            try {
                Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
                return objectKey;
            } catch (IOException moveError) {
                throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to promote merged upload");
            }
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to promote merged upload");
        }
    }

    @Override
    public void cleanupTemporaryObjects() {
        Path mergingDir = this.rootDir.resolve(MERGING_DIR).normalize();
        if (!Files.exists(mergingDir)) {
            return;
        }
        long cutoff = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(1);
        try (Stream<Path> stream = Files.list(mergingDir)) {
            for (Path path : stream.filter(Files::isRegularFile).toList()) {
                try {
                    if (Files.getLastModifiedTime(path).toMillis() < cutoff) {
                        Files.deleteIfExists(path);
                    }
                } catch (IOException ignored) {
                    // A later cleanup pass can retry abandoned temporary objects.
                }
            }
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "Failed to clean temporary merge objects");
        }
    }

    private void cleanupChunkDir(Path chunkDir) {
        if (!Files.exists(chunkDir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(chunkDir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    private Path resolveChunkDir(String uploadId) {
        if (uploadId == null || !uploadId.matches("[a-zA-Z0-9_-]{4,64}")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Invalid uploadId");
        }
        Path chunksRoot = this.rootDir.resolve(CHUNKS_DIR).normalize();
        Path resolved = chunksRoot.resolve(uploadId).normalize();
        if (!resolved.startsWith(chunksRoot)) {
            throw new BizException(ErrorCode.FORBIDDEN, "Invalid chunk directory");
        }
        return resolved;
    }

    private String toObjectKey(Path path) {
        return this.rootDir.relativize(path).toString().replace('\\', '/');
    }

    private Path resolveExistingFile(String objectKey) {
        Path target = resolveSafePath(objectKey);
        if (!Files.exists(target) || !Files.isRegularFile(target)) {
            throw new BizException(ErrorCode.NOT_FOUND, "File not found");
        }
        return target;
    }

    private Path resolveSafePath(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "Invalid object key");
        }
        Path resolved = this.rootDir.resolve(objectKey).normalize();
        if (!resolved.startsWith(this.rootDir)) {
            throw new BizException(ErrorCode.FORBIDDEN, "Invalid file path");
        }
        return resolved;
    }

    private String extractSafeExtension(String filename) {
        if (filename == null) {
            return "";
        }
        String base = Paths.get(filename).getFileName().toString().toLowerCase();
        if (base.endsWith(".tar.gz")) {
            return "tar.gz";
        }
        int idx = base.lastIndexOf('.');
        if (idx < 0 || idx == base.length() - 1) {
            return "";
        }
        return base.substring(idx + 1).replaceAll("[^a-zA-Z0-9]", "");
    }

    private static final class BoundedChannelInputStream extends InputStream {

        private final SeekableByteChannel channel;
        private long remaining;

        private BoundedChannelInputStream(SeekableByteChannel channel, long length) {
            this.channel = channel;
            this.remaining = Math.max(0L, length);
        }

        @Override
        public int read() throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            byte[] one = new byte[1];
            int n = read(one, 0, 1);
            return n == -1 ? -1 : (one[0] & 0xFF);
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (remaining <= 0) {
                return -1;
            }
            int toRead = (int) Math.min(len, remaining);
            ByteBuffer buffer = ByteBuffer.wrap(b, off, toRead);
            int read = channel.read(buffer);
            if (read > 0) {
                remaining -= read;
            }
            return read;
        }

        @Override
        public void close() throws IOException {
            channel.close();
        }
    }
}
