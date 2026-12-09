package com.studyhub.domain.port;

import java.io.InputStream;
import java.util.List;

/**
 * Storage abstraction allowing seamless swap between local isolated disk, MinIO, or OSS.
 */
public interface StorageService {

    /**
     * Store a file stream safely and return the generated relative object key.
     */
    String store(InputStream content, String originalFilename, String contentType);

    /**
     * Load a stored file stream by its relative object key.
     */
    InputStream load(String objectKey);

    /**
     * Load a byte range [offset, offset + length) for HTTP 206 resumable downloads.
     */
    InputStream loadRange(String objectKey, long offset, long length);

    /**
     * Read the first up to maxBytes bytes of a stored object for magic-byte inspection.
     */
    byte[] readHeader(String objectKey, int maxBytes);

    /**
     * Return stored file size in bytes.
     */
    long size(String objectKey);

    /**
     * Delete a stored file if present.
     */
    void delete(String objectKey);

    /**
     * Store an upload chunk into an isolated temporary staging area.
     */
    String storeChunk(String uploadId, int chunkIndex, InputStream content);

    /**
     * List already uploaded chunk indices for resumable upload status checks.
     */
    List<Integer> listChunks(String uploadId);

    /**
     * Delete one staged chunk if present.
     */
    void deleteChunk(String uploadId, int chunkIndex);

    /**
     * Delete all staged objects belonging to an upload session.
     */
    void cleanupUpload(String uploadId);

    /**
     * List upload ids that currently have a staging directory.
     */
    List<String> listUploadIds();

    /**
     * Stream-merge chunks into a temporary object. Chunks are deliberately retained until the
     * caller has validated size, checksum and magic bytes and committed the attachment.
     */
    MergedObject mergeChunks(String uploadId, int totalChunks, String targetExt);

    /**
     * Atomically promote a validated temporary merged object to its final UUID object key.
     */
    String promoteMergedObject(String temporaryObjectKey, String targetExt);

    /**
     * Remove abandoned temporary merge objects.
     */
    void cleanupTemporaryObjects();

    record MergedObject(String objectKey, String sha256Hex, long sizeBytes) {
    }
}
