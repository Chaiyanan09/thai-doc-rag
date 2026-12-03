package com.chaiyanan09.thairag.search;

import com.chaiyanan09.thairag.auth.Viewer;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/** ค้นอย่างเดียวไม่ถาม LLM ใช้ดูว่าระบบดึง chunk ไหนมา (eval วัดการค้นผ่านตัวนี้) */
@Service
public class SearchService {

    public static final int MAX_LIMIT = 20;

    private final Retriever retriever;

    public SearchService(Retriever retriever) {
        this.retriever = retriever;
    }

    /**
     * documentIds ว่างหรือ null = ค้นทุกเอกสารที่ viewer เห็นได้
     * mode/keywordWeight/rrfK/keywordSlots เป็น null = ใช้ค่าตั้งของ backend
     */
    public SearchResponse search(String query, int limit, List<UUID> documentIds, Viewer viewer,
                                 String mode, Double keywordWeight, Integer rrfK, Integer keywordSlots) {
        String q = query == null ? "" : query.strip();
        if (q.isEmpty()) {
            throw new IllegalArgumentException("กรุณาพิมพ์คำค้นหา");
        }
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit ต้องอยู่ระหว่าง 1 ถึง " + MAX_LIMIT);
        }
        Retriever.Options options = retriever.defaults().with(mode, keywordWeight, rrfK, keywordSlots);
        return new SearchResponse(q, retriever.retrieve(q, limit, documentIds, viewer, options));
    }
}
