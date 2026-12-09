package com.studyhub.app.service;

import com.studyhub.app.dto.attachment.AttachmentVO;
import com.studyhub.app.dto.attachment.ChunkUploadResponse;
import com.studyhub.app.dto.attachment.InitUploadRequest;
import com.studyhub.app.dto.attachment.InitUploadResponse;
import com.studyhub.app.dto.attachment.UploadStatusResponse;
import com.studyhub.app.service.impl.AttachmentServiceImpl;
import com.studyhub.common.auth.AuthenticatedUser;
import com.studyhub.common.auth.RolePolicy;
import com.studyhub.common.constant.AttachmentConstants;
import com.studyhub.common.exception.BizException;
import com.studyhub.common.exception.ErrorCode;
import com.studyhub.domain.enums.DocStatus;
import com.studyhub.domain.enums.UploadStatus;
import com.studyhub.domain.event.DomainEventPublisher;
import com.studyhub.domain.model.DocAttachment;
import com.studyhub.domain.model.StudyDocument;
import com.studyhub.domain.model.UploadSession;
import com.studyhub.domain.port.AttachmentRepository;
import com.studyhub.domain.port.DocumentRepository;
import com.studyhub.domain.port.StorageService;
import com.studyhub.domain.port.UploadRepository;
import com.studyhub.infra.mapper.DocAttachmentMapper;
import com.studyhub.infra.mapper.UploadMapper;
import com.studyhub.infra.repository.AttachmentRepositoryImpl;
import com.studyhub.infra.repository.UploadRepositoryImpl;
import com.studyhub.infra.storage.LocalIsolatedStorageService;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionTemplate;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 使用真实 H2、Flyway、MyBatis 与事务代理验证上传契约和并发行为。
 */
class UploadPersistenceIntegrationTest {

    private static final byte[] PDF = "%PDF-1.4\nstudyhub\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] OTHER_PDF = "%PDF-1.4\nreplace!\n".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path tempDir;

    private AnnotationConfigApplicationContext context;
    private AttachmentService attachmentService;
    private AttachmentRepository attachmentRepository;
    private DocumentRepository documentRepository;
    private UploadRepository uploadRepository;
    private StorageService storageService;
    private UploadSessionCleanupService cleanupService;
    private JdbcTemplate jdbcTemplate;
    private AuthenticatedUser author;

    @BeforeEach
    void setUp() {
        String url = "jdbc:h2:mem:upload_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test",
                Map.of("test.db.url", url, "test.storage.dir", tempDir.toString())));
        context.register(TestConfig.class);
        context.refresh();

        attachmentService = context.getBean(AttachmentService.class);
        attachmentRepository = context.getBean(AttachmentRepository.class);
        documentRepository = context.getBean(DocumentRepository.class);
        uploadRepository = context.getBean(UploadRepository.class);
        storageService = context.getBean(StorageService.class);
        cleanupService = context.getBean(UploadSessionCleanupService.class);
        jdbcTemplate = new JdbcTemplate(context.getBean(DataSource.class));
        author = new TestAuthenticatedUser(101L, "lin", "jti", Instant.now().plusSeconds(3600),
                List.of(RolePolicy.AUTHOR), List.of());

        StudyDocument document = StudyDocument.builder()
                .id("doc-1").authorId(101L).status(DocStatus.DRAFT.getCode()).build();
        when(documentRepository.findById("doc-1")).thenReturn(Optional.of(document));
        when(documentRepository.findByIdForUpdate("doc-1")).thenReturn(Optional.of(document));
    }

    @AfterEach
    void tearDown() {
        context.close();
    }

    @Test
    void initIsIdempotentAndInstantUploadPersistsCompletedSession() {
        String objectKey = storageService.store(new ByteArrayInputStream(PDF), "guide.pdf", "application/pdf");
        attachmentRepository.insert(DocAttachment.builder()
                .id("att-existing").docId("doc-1").objectKey(objectKey)
                .fileName("guide.pdf").ext("pdf").mimeType("application/pdf")
                .sizeBytes((long) PDF.length).sha256(sha256(PDF)).kind(0)
                .description("").downloadCount(0).requiresAuth(false).build());
        InitUploadRequest request = request("guide.pdf", PDF.length, sha256(PDF));
        InitUploadResponse first = attachmentService.initChunkUpload(author, request, "init-1");
        assertTrue(first.isInstantUpload());
        assertNotNull(first.getUploadId());
        assertEquals(UploadStatus.COMPLETED.name(), first.getStatus());
        assertNotNull(first.getAttachment());

        InitUploadResponse second = attachmentService.initChunkUpload(author, request, "init-1");
        assertEquals(first.getUploadId(), second.getUploadId());
        assertEquals(first.getAttachment().getId(), second.getAttachment().getId());

        InitUploadRequest normal = request("normal.pdf", PDF.length, null);
        InitUploadResponse created = attachmentService.initChunkUpload(author, normal, "init-2");
        InitUploadResponse repeated = attachmentService.initChunkUpload(author, normal, "init-2");
        assertFalse(created.isInstantUpload());
        assertEquals(created.getUploadId(), repeated.getUploadId());
        assertEquals(created.getExpiresAt(), repeated.getExpiresAt());
    }

    @Test
    void statusResumesAfterRestartAndChunkSupportsChecksumDuplicateAndReplacement() {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        ChunkUploadResponse uploaded = attachmentService.uploadChunk(author, init.getUploadId(), 0,
                new ByteArrayInputStream(PDF), sha256(PDF));
        assertTrue(uploaded.isReceived());
        assertFalse(uploaded.isDuplicate());

        AttachmentService restarted = new AttachmentServiceImpl(attachmentRepository, documentRepository,
                storageService, mock(DomainEventPublisher.class), uploadRepository, mock(com.studyhub.domain.port.DocumentTrashRepository.class));
        UploadStatusResponse status = restarted.getUploadStatus(author, init.getUploadId());
        assertEquals(List.of(0), status.getUploadedChunks());
        assertEquals(PDF.length, status.getReceivedBytes());
        assertEquals(PDF.length, status.getTotalBytes());
        assertEquals(init.getExpiresAt(), status.getExpiresAt());

        ChunkUploadResponse duplicate = restarted.uploadChunk(author, init.getUploadId(), 0,
                new ByteArrayInputStream(PDF), sha256(PDF));
        assertTrue(duplicate.isDuplicate());

        assertThrows(BizException.class, () -> restarted.uploadChunk(author, init.getUploadId(), 0,
                new ByteArrayInputStream(PDF), "0".repeat(64)));
        assertThrows(BizException.class, () -> restarted.uploadChunk(author, init.getUploadId(), 0,
                new ByteArrayInputStream(new byte[PDF.length - 1]), sha256(PDF)));

        ChunkUploadResponse replacement = restarted.uploadChunk(author, init.getUploadId(), 0,
                new ByteArrayInputStream(OTHER_PDF), sha256(OTHER_PDF));
        assertFalse(replacement.isDuplicate());
        AttachmentVO completed = restarted.completeChunkUpload(author, init.getUploadId());
        assertEquals(sha256(OTHER_PDF), completed.getSha256());
    }

    @Test
    void multiChunkUploadUsesExactChunkSizesAndSupportsResume() {
        int chunkSize = AttachmentConstants.CHUNK_SIZE_BYTES;
        byte[] data = new byte[chunkSize + 123];
        System.arraycopy(PDF, 0, data, 0, PDF.length);
        InitUploadResponse init = attachmentService.initChunkUpload(author,
                request("large.pdf", data.length, sha256(data)));
        assertEquals(2, init.getTotalChunks());

        attachmentService.uploadChunk(author, init.getUploadId(), 0,
                new ByteArrayInputStream(Arrays.copyOfRange(data, 0, chunkSize)),
                sha256(Arrays.copyOfRange(data, 0, chunkSize)));
        UploadStatusResponse resumed = attachmentService.getUploadStatus(author, init.getUploadId());
        assertEquals(List.of(0), resumed.getUploadedChunks());
        assertEquals(chunkSize, resumed.getReceivedBytes());

        attachmentService.uploadChunk(author, init.getUploadId(), 1,
                new ByteArrayInputStream(Arrays.copyOfRange(data, chunkSize, data.length)),
                sha256(Arrays.copyOfRange(data, chunkSize, data.length)));
        AttachmentVO completed = attachmentService.completeChunkUpload(author, init.getUploadId());
        assertEquals(data.length, completed.getSizeBytes());
        assertEquals(sha256(data), completed.getSha256());
    }

    @Test
    void completeRejectsMissingChunksAndRetainsSessionAndChunksAfterValidationFailure() {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        BizException missing = assertThrows(BizException.class,
                () -> attachmentService.completeChunkUpload(author, init.getUploadId()));
        assertEquals(ErrorCode.CONFLICT, missing.getErrorCode());

        byte[] invalid = "X".repeat(PDF.length).getBytes(StandardCharsets.US_ASCII);
        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(invalid));
        BizException magic = assertThrows(BizException.class,
                () -> attachmentService.completeChunkUpload(author, init.getUploadId()));
        assertEquals(ErrorCode.BAD_REQUEST, magic.getErrorCode());
        UploadStatusResponse retained = attachmentService.getUploadStatus(author, init.getUploadId());
        assertEquals(List.of(0), retained.getUploadedChunks());
        assertEquals(UploadStatus.UPLOADING.name(), retained.getStatus());

        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(PDF));
        assertNotNull(attachmentService.completeChunkUpload(author, init.getUploadId()).getId());
    }

    @Test
    void completeVerifiesOverallChecksumAndIsIdempotent() {
        InitUploadResponse init = attachmentService.initChunkUpload(author,
                request("guide.pdf", PDF.length, "0".repeat(64)));
        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(PDF));
        BizException mismatch = assertThrows(BizException.class,
                () -> attachmentService.completeChunkUpload(author, init.getUploadId()));
        assertEquals(ErrorCode.BAD_REQUEST, mismatch.getErrorCode());
        assertEquals(List.of(0), attachmentService.getUploadStatus(author, init.getUploadId()).getUploadedChunks());

        InitUploadResponse valid = attachmentService.initChunkUpload(author, request("valid.pdf", PDF.length, null));
        attachmentService.uploadChunk(author, valid.getUploadId(), 0, new ByteArrayInputStream(PDF));
        AttachmentVO first = attachmentService.completeChunkUpload(author, valid.getUploadId());
        AttachmentVO second = attachmentService.completeChunkUpload(author, valid.getUploadId());
        assertEquals(first.getId(), second.getId());
        assertEquals(UploadStatus.COMPLETED.name(),
                attachmentService.getUploadStatus(author, valid.getUploadId()).getStatus());
        assertTrue(storageService.listChunks(valid.getUploadId()).isEmpty());
    }

    @Test
    void cancelIsIdempotentAndRejectsFurtherChunkOperations() {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(PDF));
        attachmentService.cancelUpload(author, init.getUploadId());
        attachmentService.cancelUpload(author, init.getUploadId());

        BizException gone = assertThrows(BizException.class,
                () -> attachmentService.getUploadStatus(author, init.getUploadId()));
        assertEquals(ErrorCode.GONE, gone.getErrorCode());
        assertThrows(BizException.class, () -> attachmentService.uploadChunk(author, init.getUploadId(), 0,
                new ByteArrayInputStream(PDF)));
        assertTrue(storageService.listChunks(init.getUploadId()).isEmpty());
        assertEquals(UploadStatus.CANCELLED.name(),
                uploadRepository.findOwned(init.getUploadId(), author.getUserId()).orElseThrow().getStatus().name());
    }

    @Test
    void cleanupMarksExpiredSessionsAndRemovesOrphanChunks() {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(PDF));
        jdbcTemplate.update("UPDATE upload_session SET expires_at = ? WHERE upload_id = ?",
                LocalDateTime.now().minusMinutes(1), init.getUploadId());

        assertEquals(ErrorCode.GONE, assertThrows(BizException.class,
                () -> attachmentService.getUploadStatus(author, init.getUploadId())).getErrorCode());
        assertEquals(1, cleanupService.cleanupExpiredSessions());
        UploadSession expired = uploadRepository.findOwned(init.getUploadId(), author.getUserId()).orElseThrow();
        assertEquals(UploadStatus.EXPIRED, expired.getStatus());
        assertTrue(storageService.listChunks(init.getUploadId()).isEmpty());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM upload_chunk WHERE upload_id = ?",
                Integer.class, init.getUploadId()));

        storageService.storeChunk("orphan-upload", 0, new ByteArrayInputStream(PDF));
        assertEquals(1, cleanupService.cleanupOrphanChunks());
        assertTrue(storageService.listChunks("orphan-upload").isEmpty());
    }

    @Test
    void concurrentCompleteCallsReturnTheSameAttachment() throws Exception {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(PDF));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<AttachmentVO> first = executor.submit(() -> {
                start.await();
                return attachmentService.completeChunkUpload(author, init.getUploadId());
            });
            Future<AttachmentVO> second = executor.submit(() -> {
                start.await();
                return attachmentService.completeChunkUpload(author, init.getUploadId());
            });
            start.countDown();
            assertEquals(first.get(10, TimeUnit.SECONDS).getId(), second.get(10, TimeUnit.SECONDS).getId());
            assertEquals(1, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM doc_attachment WHERE doc_id = 'doc-1'",
                    Integer.class));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void completeLockRejectsConcurrentChunkReplacement() throws Exception {
        LatchedStorageService latched = (LatchedStorageService) storageService;
        latched.mergeEntered = new CountDownLatch(1);
        latched.allowMerge = new CountDownLatch(1);
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(PDF));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch chunkStarted = new CountDownLatch(1);
        try {
            Future<AttachmentVO> completing = executor.submit(() ->
                    attachmentService.completeChunkUpload(author, init.getUploadId()));
            assertTrue(latched.mergeEntered.await(10, TimeUnit.SECONDS));
            Future<ChunkUploadResponse> chunking = executor.submit(() -> {
                chunkStarted.countDown();
                return attachmentService.uploadChunk(author, init.getUploadId(), 0,
                        new ByteArrayInputStream(OTHER_PDF), sha256(OTHER_PDF));
            });
            assertTrue(chunkStarted.await(10, TimeUnit.SECONDS));
            latched.allowMerge.countDown();
            assertNotNull(completing.get(10, TimeUnit.SECONDS));
            java.util.concurrent.ExecutionException rejected = assertThrows(java.util.concurrent.ExecutionException.class,
                    () -> chunking.get(10, TimeUnit.SECONDS));
            assertInstanceOfBizException(rejected, ErrorCode.GONE);
        } finally {
            latched.allowMerge.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void completeRejectsStoredChunkThatNoLongerMatchesRecordedChecksum() {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        attachmentService.uploadChunk(author, init.getUploadId(), 0, new ByteArrayInputStream(PDF), sha256(PDF));
        storageService.storeChunk(init.getUploadId(), 0, new ByteArrayInputStream(OTHER_PDF));

        BizException mismatch = assertThrows(BizException.class,
                () -> attachmentService.completeChunkUpload(author, init.getUploadId()));
        assertEquals(ErrorCode.CONFLICT, mismatch.getErrorCode());
        assertEquals(List.of(0), attachmentService.getUploadStatus(author, init.getUploadId()).getUploadedChunks());
    }

    @Test
    void terminalCleanupAttemptsAreSpacedSoLaterBatchesCanProgress() {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        attachmentService.cancelUpload(author, init.getUploadId());
        jdbcTemplate.update("UPDATE upload_session SET updated_at = ? WHERE upload_id = ?",
                LocalDateTime.now().minusMinutes(10), init.getUploadId());

        assertEquals(1, cleanupService.cleanupTerminalSessions());
        assertEquals(0, cleanupService.cleanupTerminalSessions());
        jdbcTemplate.update("UPDATE upload_session SET updated_at = ? WHERE upload_id = ?",
                LocalDateTime.now().minusMinutes(10), init.getUploadId());
        assertEquals(1, cleanupService.cleanupTerminalSessions());
    }

    @Test
    void repositoryQueriesEnforceUserAndDocumentOwnership() {
        InitUploadResponse init = attachmentService.initChunkUpload(author, request("guide.pdf", PDF.length, null));
        AuthenticatedUser other = new TestAuthenticatedUser(202L, "other", "jti", Instant.now().plusSeconds(3600),
                List.of(RolePolicy.AUTHOR), List.of());
        assertTrue(uploadRepository.findOwned(init.getUploadId(), other.getUserId()).isEmpty());
        assertTrue(uploadRepository.findChunks(init.getUploadId(), other.getUserId(), "doc-1").isEmpty());
        assertTrue(uploadRepository.findChunk(init.getUploadId(), 0, author.getUserId(), "doc-2").isEmpty());
        assertEquals(0, jdbcTemplate.queryForObject("SELECT COUNT(*) FROM information_schema.table_constraints "
                + "WHERE constraint_type = 'FOREIGN KEY' AND lower(table_name) IN ('upload_session','upload_chunk')",
                Integer.class));
    }

    private InitUploadRequest request(String fileName, long size, String sha256) {
        InitUploadRequest request = new InitUploadRequest();
        request.setDocId("doc-1");
        request.setFileName(fileName);
        request.setSizeBytes(size);
        request.setSha256(sha256);
        return request;
    }

    private String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void assertInstanceOfBizException(java.util.concurrent.ExecutionException exception,
                                             ErrorCode errorCode) {
        assertTrue(exception.getCause() instanceof BizException);
        assertEquals(errorCode, ((BizException) exception.getCause()).getErrorCode());
    }

    @Configuration
    @EnableTransactionManagement
    static class TestConfig {

        @Bean
        DataSource dataSource(@org.springframework.beans.factory.annotation.Value("${test.db.url}") String url) {
            return new DriverManagerDataSource(url, "sa", "");
        }

        @Bean
        Flyway flyway(DataSource dataSource) {
            Flyway flyway = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                    .cleanDisabled(false).load();
            flyway.migrate();
            return flyway;
        }

        @Bean
        SqlSessionFactory sqlSessionFactory(DataSource dataSource) throws Exception {
            SqlSessionFactoryBean bean = new SqlSessionFactoryBean();
            bean.setDataSource(dataSource);
            org.apache.ibatis.session.Configuration configuration = new org.apache.ibatis.session.Configuration();
            configuration.setMapUnderscoreToCamelCase(true);
            bean.setConfiguration(configuration);
            bean.setMapperLocations(new ClassPathResource("mapper/UploadMapper.xml"),
                    new ClassPathResource("mapper/DocAttachmentMapper.xml"));
            return bean.getObject();
        }

        @Bean
        SqlSessionTemplate sqlSessionTemplate(SqlSessionFactory factory) {
            return new SqlSessionTemplate(factory);
        }

        @Bean
        UploadMapper uploadMapper(SqlSessionTemplate template) {
            return template.getMapper(UploadMapper.class);
        }

        @Bean
        DocAttachmentMapper docAttachmentMapper(SqlSessionTemplate template) {
            return template.getMapper(DocAttachmentMapper.class);
        }

        @Bean
        PlatformTransactionManager transactionManager(DataSource dataSource) {
            return new DataSourceTransactionManager(dataSource);
        }

        @Bean
        UploadRepository uploadRepository(UploadMapper mapper) {
            return new UploadRepositoryImpl(mapper);
        }

        @Bean
        AttachmentRepository attachmentRepository(DocAttachmentMapper mapper) {
            return new AttachmentRepositoryImpl(mapper);
        }

        @Bean
        DocumentRepository documentRepository() {
            return mock(DocumentRepository.class);
        }

        @Bean
        DomainEventPublisher domainEventPublisher() {
            return mock(DomainEventPublisher.class);
        }

        @Bean
        StorageService storageService(@org.springframework.beans.factory.annotation.Value("${test.storage.dir}")
                                      String directory) {
            return new LatchedStorageService(directory);
        }

        @Bean
        AttachmentService attachmentService(AttachmentRepository attachmentRepository,
                                            DocumentRepository documentRepository,
                                            StorageService storageService,
                                            DomainEventPublisher domainEventPublisher,
                                            UploadRepository uploadRepository) {
            return new AttachmentServiceImpl(attachmentRepository, documentRepository, storageService,
                    domainEventPublisher, uploadRepository, mock(com.studyhub.domain.port.DocumentTrashRepository.class));
        }

        @Bean
        UploadSessionCleanupService uploadSessionCleanupService(PlatformTransactionManager transactionManager,
                                                                UploadRepository uploadRepository,
                                                                StorageService storageService) {
            return new UploadSessionCleanupService(transactionManager, uploadRepository, storageService);
        }
    }

    private static final class LatchedStorageService extends LocalIsolatedStorageService {

        private volatile CountDownLatch mergeEntered = new CountDownLatch(0);
        private volatile CountDownLatch allowMerge = new CountDownLatch(0);

        private LatchedStorageService(String directory) {
            super(directory);
        }

        @Override
        public MergedObject mergeChunks(String uploadId, int totalChunks, String targetExt) {
            mergeEntered.countDown();
            try {
                if (!allowMerge.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Timed out waiting to release merge");
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            }
            return super.mergeChunks(uploadId, totalChunks, targetExt);
        }
    }
}
