package com.chaiyanan09.thairag.search;

import com.chaiyanan09.thairag.auth.Viewer;
import com.chaiyanan09.thairag.chunk.ChunkRepository;
import com.chaiyanan09.thairag.chunk.SearchHit;
import com.chaiyanan09.thairag.client.ModelServiceClient;
import com.chaiyanan09.thairag.client.QueryEmbedding;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * ค้น chunk ที่ตรงกับคำถาม ใช้ร่วมกันทั้งแชทและ GET /api/search (eval วัดการค้นผ่าน endpoint นั้น)
 *
 * vector = ค้นตามความหมายอย่างเดียว (แบบเดิม)
 * hybrid = ช่องแรกๆ เป็นผลค้นตามความหมายตามเดิม keywordSlots ช่องท้ายเป็นชิ้นที่ตรงคำค้น (BM25) มากที่สุด
 *          ที่ยังไม่อยู่ในช่องก่อนหน้า (ไม่มีชิ้นไหนตรงคำค้น = เหมือน vector)
 * rrf    = รวมอันดับทุกช่องด้วย Reciprocal Rank Fusion (keywordWeight, rrfK) วัดแล้วคำถามภาษาพูดอันดับแย่ลง
 *          เก็บไว้เทียบใน eval
 * ดู ChunkRepository#search
 */
@Component
public class Retriever {

    public enum Mode { VECTOR, HYBRID, RRF }

    /** ค่าการค้นที่ใช้ได้ทีละคำขอ (eval ส่งมาเทียบหลายค่าได้โดยไม่ต้องรีสตาร์ต) */
    public record Options(Mode mode, double keywordWeight, int rrfK, int keywordSlots) {

        public Options {
            if (mode == null) {
                throw new IllegalArgumentException("ต้องระบุวิธีค้น (vector, hybrid หรือ rrf)");
            }
            if (keywordWeight < 0 || keywordWeight > 5) {
                throw new IllegalArgumentException("keywordWeight ต้องอยู่ระหว่าง 0 ถึง 5");
            }
            if (rrfK < 1 || rrfK > 1000) {
                throw new IllegalArgumentException("rrfK ต้องอยู่ระหว่าง 1 ถึง 1000");
            }
            if (keywordSlots < 1 || keywordSlots > 20) {
                throw new IllegalArgumentException("keywordSlots ต้องอยู่ระหว่าง 1 ถึง 20");
            }
        }

        /** ใช้ค่าที่ส่งมา ถ้าไม่ส่ง (null) ใช้ค่าเดิม */
        public Options with(String mode, Double keywordWeight, Integer rrfK, Integer keywordSlots) {
            return new Options(mode == null ? this.mode : parseMode(mode),
                    keywordWeight == null ? this.keywordWeight : keywordWeight,
                    rrfK == null ? this.rrfK : rrfK,
                    keywordSlots == null ? this.keywordSlots : keywordSlots);
        }
    }

    private final ChunkRepository chunks;
    private final ModelServiceClient modelService;
    private final Options defaults;
    private final int candidates;

    public Retriever(ChunkRepository chunks,
                     ModelServiceClient modelService,
                     @Value("${app.search.mode:hybrid}") String mode,
                     @Value("${app.search.keyword-weight:1.0}") double keywordWeight,
                     @Value("${app.search.rrf-k:60}") int rrfK,
                     @Value("${app.search.keyword-slots:1}") int keywordSlots,
                     @Value("${app.search.candidates:50}") int candidates) {
        this.chunks = chunks;
        this.modelService = modelService;
        this.defaults = new Options(parseMode(mode), keywordWeight, rrfK, keywordSlots);
        this.candidates = candidates;
    }

    public Options defaults() {
        return defaults;
    }

    public List<SearchHit> retrieve(String query, int limit, Collection<UUID> documentIds, Viewer viewer) {
        return retrieve(query, limit, documentIds, viewer, defaults);
    }

    public List<SearchHit> retrieve(String query, int limit, Collection<UUID> documentIds, Viewer viewer,
                                    Options options) {
        int pool = Math.max(candidates, limit);
        var fusion = options.mode() == Mode.RRF
                ? ChunkRepository.Fusion.rrf(pool, options.rrfK(), options.keywordWeight())
                : ChunkRepository.Fusion.keywordSlots(pool, Math.max(limit - options.keywordSlots(), 0));
        if (options.mode() == Mode.VECTOR) {
            float[] vector = modelService.embed(List.of(query)).get(0);
            return chunks.search(vector, List.of(), limit, documentIds, viewer, fusion);
        }
        QueryEmbedding q = modelService.embedQuery(query);
        return chunks.search(q.vector(), q.keywords(), limit, documentIds, viewer, fusion);
    }

    static Mode parseMode(String mode) {
        try {
            return Mode.valueOf(mode.strip().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("วิธีค้นต้องเป็น vector, hybrid หรือ rrf (ได้ '" + mode + "')", e);
        }
    }
}
