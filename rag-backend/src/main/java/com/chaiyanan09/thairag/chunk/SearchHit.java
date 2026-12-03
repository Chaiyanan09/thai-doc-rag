package com.chaiyanan09.thairag.chunk;

import java.util.UUID;

/**
 * chunk ที่ค้นเจอ 1 ชิ้น
 *
 * @param score       cosine similarity กับคำถาม (ยิ่งใกล้ 1 ยิ่งตรง) มีทุกชิ้นแม้เจอจากการค้นแบบ keyword
 * @param keywordRank อันดับจากการค้นแบบ keyword (1 = ตรงคำมากที่สุด) null = ไม่ได้ค้นแบบ keyword หรือไม่มีคำตรงเลย
 */
public record SearchHit(
        long chunkId,
        UUID documentId,
        String filename,
        int page,
        String content,
        double score,
        Integer keywordRank
) {

    public SearchHit(long chunkId, UUID documentId, String filename, int page, String content, double score) {
        this(chunkId, documentId, filename, page, content, score, null);
    }
}
