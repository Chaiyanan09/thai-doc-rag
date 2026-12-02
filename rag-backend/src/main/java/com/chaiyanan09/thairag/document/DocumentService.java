package com.chaiyanan09.thairag.document;

import com.chaiyanan09.thairag.auth.Viewer;
import com.chaiyanan09.thairag.chunk.ChunkRepository;
import com.chaiyanan09.thairag.client.IngestResult;
import com.chaiyanan09.thairag.client.ModelServiceClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class DocumentService {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    private final DocumentRepository documents;
    private final ChunkRepository chunks;
    private final ModelServiceClient modelService;
    private final TransactionTemplate tx;
    private final int embedBatchSize;

    public DocumentService(DocumentRepository documents,
                           ChunkRepository chunks,
                           ModelServiceClient modelService,
                           PlatformTransactionManager transactionManager,
                           @Value("${app.embed.batch-size:32}") int embedBatchSize) {
        this.documents = documents;
        this.chunks = chunks;
        this.modelService = modelService;
        this.tx = new TransactionTemplate(transactionManager);
        this.embedBatchSize = embedBatchSize;
    }

    /**
     * อัปโหลด PDF: ถ้าผู้ใช้คนนี้ (หรือเอกสารกลาง) มีไฟล์เดียวกันอยู่แล้ว (SHA-256 ตรงกัน) ส่งเอกสารเดิมกลับทันที
     * ไฟล์เดียวกันของผู้ใช้คนอื่นไม่นับ เพื่อไม่ให้รู้ได้ว่าคนอื่นมีไฟล์อะไร
     * ไม่อย่างนั้น บันทึกสถานะ PROCESSING -> ให้ Python อ่านและตัด chunk -> สร้าง embedding
     * -> บันทึก chunk ทั้งหมดและเปลี่ยนเป็น READY ใน transaction เดียว
     *
     * ไม่ครอบทั้งเมธอดด้วย @Transactional เพราะการเรียก model service ใช้เวลานาน
     * ไม่ควรถือ connection ของฐานข้อมูลไว้ระหว่างรอ
     */
    public DocumentResponse upload(MultipartFile file, Viewer viewer) {
        byte[] pdf = readBytes(file);
        if (!looksLikePdf(pdf)) {
            throw new IllegalArgumentException("ไฟล์นี้ไม่ใช่ PDF");
        }
        String filename = file.getOriginalFilename() == null ? "document.pdf" : file.getOriginalFilename();
        String hash = sha256(pdf);

        Optional<Document> existing = findSameFile(hash, viewer);
        if (existing.isPresent()) {
            log.info("Document {} reused for {} (same file already uploaded)", existing.get().getId(), filename);
            return DocumentResponse.from(existing.get());
        }

        Document doc = documents.save(new Document(filename, hash, viewer.userId()));
        try {
            IngestResult ingested = modelService.ingest(pdf);
            if (ingested.chunks() == null || ingested.chunks().isEmpty()) {
                throw new IllegalArgumentException("ไม่พบข้อความใน PDF นี้ (อาจเป็นไฟล์สแกน ต้องใช้ OCR)");
            }
            List<float[]> vectors = embedAll(ingested.chunks());

            tx.executeWithoutResult(status -> {
                chunks.insertAll(doc.getId(), ingested.chunks(), vectors);
                doc.markReady(ingested.pageCount(), ingested.chunks().size(), ingested.emptyPages());
                documents.save(doc);
            });
            log.info("Document {} ready: {} pages, {} chunks", doc.getId(), doc.getPageCount(), doc.getChunkCount());
            return DocumentResponse.from(doc);
        } catch (RuntimeException e) {
            doc.markFailed(e.getMessage());
            documents.save(doc);
            log.warn("Document {} failed: {}", doc.getId(), e.getMessage());
            throw e;
        }
    }

    /** เอกสารกลาง + เอกสารของผู้ใช้คนนี้ (สคริปต์ที่ใช้ API key เห็นเฉพาะเอกสารกลาง) */
    @Transactional(readOnly = true)
    public List<DocumentResponse> list(Viewer viewer) {
        List<Document> visible = viewer.isService()
                ? documents.findByOwnerIdIsNullOrderByCreatedAtDesc()
                : documents.findVisibleTo(viewer.userId());
        return visible.stream().map(DocumentResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public DocumentResponse get(UUID id, Viewer viewer) {
        return DocumentResponse.from(findVisible(id, viewer));
    }

    /** ลบได้เฉพาะเอกสารของตัวเอง chunk ถูกลบตามด้วย ON DELETE CASCADE ในฐานข้อมูล */
    @Transactional
    public void delete(UUID id, Viewer viewer) {
        Document doc = findVisible(id, viewer);
        if (!viewer.canDelete(doc.getOwnerId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "เอกสารกลางลบจากหน้าเว็บไม่ได้");
        }
        documents.delete(doc);
    }

    /** เอกสารของคนอื่นตอบเหมือนไม่มีอยู่ (404) ไม่บอกว่ามีแต่ไม่มีสิทธิ์ */
    private Document findVisible(UUID id, Viewer viewer) {
        return documents.findById(id)
                .filter(doc -> viewer.canRead(doc.getOwnerId()))
                .orElseThrow(() -> notFound(id));
    }

    private Optional<Document> findSameFile(String hash, Viewer viewer) {
        if (!viewer.isService()) {
            Optional<Document> own = documents.findFirstByContentHashAndStatusAndOwnerIdOrderByCreatedAtDesc(
                    hash, DocumentStatus.READY, viewer.userId());
            if (own.isPresent()) {
                return own;
            }
        }
        return documents.findFirstByContentHashAndStatusAndOwnerIdIsNullOrderByCreatedAtDesc(hash, DocumentStatus.READY);
    }

    private List<float[]> embedAll(List<IngestResult.Chunk> items) {
        List<float[]> vectors = new ArrayList<>(items.size());
        for (int from = 0; from < items.size(); from += embedBatchSize) {
            List<String> texts = items.subList(from, Math.min(from + embedBatchSize, items.size()))
                    .stream()
                    .map(IngestResult.Chunk::text)
                    .toList();
            vectors.addAll(modelService.embed(texts));
        }
        return vectors;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** ไฟล์ PDF ต้องมี "%PDF-" อยู่ใน 1024 ไบต์แรก */
    static boolean looksLikePdf(byte[] bytes) {
        int length = Math.min(bytes.length, 1024);
        return new String(bytes, 0, length, StandardCharsets.ISO_8859_1).contains("%PDF-");
    }

    private static byte[] readBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("กรุณาเลือกไฟล์ PDF");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ResponseStatusException notFound(UUID id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "ไม่พบเอกสาร " + id);
    }
}
