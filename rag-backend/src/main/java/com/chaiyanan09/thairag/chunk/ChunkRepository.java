package com.chaiyanan09.thairag.chunk;

import com.chaiyanan09.thairag.auth.Viewer;
import com.chaiyanan09.thairag.client.IngestResult;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * ตาราง chunks ใช้ SQL ตรงๆ แทน JPA เพราะคอลัมน์ vector และ operator <=> ของ pgvector
 * เขียนเป็น SQL แล้วอ่านง่ายกว่า และจะต่อยอดเป็น hybrid search ในสัปดาห์ 3 ได้ตรงๆ
 */
@Repository
public class ChunkRepository {

    private final JdbcTemplate jdbc;
    private final JdbcClient client;

    public ChunkRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        this.client = JdbcClient.create(jdbc);
    }

    public void insertAll(UUID documentId, List<IngestResult.Chunk> chunks, List<float[]> vectors) {
        if (chunks.size() != vectors.size()) {
            throw new IllegalArgumentException("chunks and vectors must have the same size");
        }
        String sql = """
                INSERT INTO chunks (document_id, chunk_index, page_number, content, content_tokens, embedding)
                VALUES (?, ?, ?, ?, ?, CAST(? AS vector))
                """;
        jdbc.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int i) throws SQLException {
                IngestResult.Chunk chunk = chunks.get(i);
                ps.setObject(1, documentId);
                ps.setInt(2, chunk.index());
                ps.setInt(3, chunk.page());
                ps.setString(4, chunk.text());
                ps.setString(5, chunk.tokens() == null ? "" : chunk.tokens());
                ps.setString(6, PgVector.format(vectors.get(i)));
            }

            @Override
            public int getBatchSize() {
                return chunks.size();
            }
        });
    }

    /**
     * วิธีรวมผลค้น 2 แบบ
     *
     * @param candidates    เอาผลแต่ละแบบมากี่อันดับก่อนรวม
     * @param semanticTop   กี่อันดับแรกจากการค้นตามความหมายที่เก็บไว้ตามเดิม (0 = ไม่เก็บ)
     * @param keywordFill   ช่องที่เหลือ: true = เรียงตามอันดับ keyword (ชิ้นที่ไม่ตรงคำค้นต่อท้ายตามอันดับความหมาย)
     *                      false = เรียงตาม Reciprocal Rank Fusion:
     *                      คะแนน = 1/(rrfK + อันดับ vector) + keywordWeight/(rrfK + อันดับ keyword)
     * @param rrfK          ค่าคงที่ของ RRF (60 ตามงานต้นฉบับ) ยิ่งมาก อันดับต้นๆ ยิ่งได้เปรียบน้อยลง
     * @param keywordWeight น้ำหนักของการค้นแบบ keyword ใน RRF เทียบกับ vector (1 = เท่ากัน)
     */
    public record Fusion(int candidates, int semanticTop, boolean keywordFill, int rrfK, double keywordWeight) {

        /** semanticTop อันดับแรกตามความหมาย ช่องที่เหลือเป็นชิ้นที่ตรงคำค้นมากที่สุดที่ยังไม่อยู่ในนั้น */
        public static Fusion keywordSlots(int candidates, int semanticTop) {
            return new Fusion(candidates, semanticTop, true, 60, 1.0);
        }

        /** รวมอันดับทุกช่องด้วย RRF */
        public static Fusion rrf(int candidates, int rrfK, double keywordWeight) {
            return new Fusion(candidates, 0, false, rrfK, keywordWeight);
        }
    }

    /**
     * หา chunk ที่ตรงกับคำถาม เฉพาะเอกสารที่ viewer เห็นได้: เอกสารกลาง (owner_id IS NULL) และเอกสารของตัวเอง
     * ถ้าส่ง documentIds มา (ไฟล์ที่แนบในแชท) จะค้นเฉพาะไฟล์เหล่านั้น โดย id ของคนอื่นที่แอบส่งมาจะถูกตัดทิ้งด้วยเงื่อนไขเดียวกัน
     *
     * ไม่มี keywords = ค้นตามความหมายอย่างเดียว (<=> คือ cosine distance ของ pgvector)
     * มี keywords = ค้นตามความหมาย + ค้นแบบ keyword ด้วย BM25 บน content_tokens (คำไทยที่ตัดด้วย PyThaiNLP
     * ตอนอัปโหลด) แล้วรวมกันตาม fusion การค้นแบบ keyword ช่วยคำที่ embedding จับไม่ได้ เช่น รหัสสาขา "M02"
     *
     * ใช้ CTE แบบ MATERIALIZED ดึง chunk ที่เห็นได้ออกมาก่อนแล้วคำนวณแบบตรงตัว เพราะถ้าใช้ HNSW index ตรงๆ
     * Postgres จะหาเพื่อนบ้านจากทุกเอกสารของทุกคนก่อนแล้วค่อยกรอง เอกสารของเราอาจโดนกรองจนเหลือไม่ถึง k ชิ้น
     * BM25 ก็คิดจาก chunk ชุดเดียวกันนี้ (คำที่หายากในเอกสารที่ค้นอยู่ได้น้ำหนักมาก)
     * (ผู้ใช้คนหนึ่งมีไม่กี่พันชิ้น คำนวณตรงตัวยังเร็ว ถ้าโตกว่านี้ใช้ hnsw.iterative_scan ของ pgvector 0.8 และ GIN index)
     */
    public List<SearchHit> search(float[] queryVector, List<String> keywords, int limit,
                                  Collection<UUID> documentIds, Viewer viewer, Fusion fusion) {
        boolean scoped = documentIds != null && !documentIds.isEmpty();
        boolean hybrid = keywords != null && !keywords.isEmpty();
        String visible = """
                WITH visible AS MATERIALIZED (
                    SELECT c.id, c.document_id, d.filename, c.page_number, c.content, c.content_tokens, c.embedding
                    FROM chunks c
                    JOIN documents d ON d.id = c.document_id
                    WHERE d.status = 'READY'
                      AND %s
                      %s
                )
                """.formatted(
                viewer.isService() ? "d.owner_id IS NULL" : "(d.owner_id IS NULL OR d.owner_id = :owner)",
                scoped ? "AND c.document_id IN (:documentIds)" : "");
        String sql = visible + (hybrid ? HYBRID : VECTOR_ONLY);
        var statement = client.sql(sql)
                .param("query", PgVector.format(queryVector))
                .param("limit", limit);
        if (hybrid) {
            statement = statement
                    .param("keywords", String.join(" ", keywords))
                    .param("candidates", fusion.candidates())
                    .param("semanticTop", fusion.semanticTop())
                    .param("keywordFill", fusion.keywordFill())
                    .param("rrfK", fusion.rrfK())
                    .param("keywordWeight", fusion.keywordWeight());
        }
        if (!viewer.isService()) {
            statement = statement.param("owner", viewer.userId());
        }
        if (scoped) {
            statement = statement.param("documentIds", List.copyOf(documentIds));
        }
        return statement.query(ChunkRepository::toHit).list();
    }

    private static final String VECTOR_ONLY = """
            SELECT id, document_id, filename, page_number, content,
                   1 - (embedding <=> CAST(:query AS vector)) AS score,
                   CAST(NULL AS bigint) AS keyword_rank
            FROM visible
            ORDER BY embedding <=> CAST(:query AS vector)
            LIMIT :limit
            """;

    /**
     * BM25 (k1 = 1.2, b = 0.75): ต่อคำ = idf * f * (k1 + 1) / (f + k1 * (1 - b + b * ความยาว chunk / ความยาวเฉลี่ย))
     * idf = ln(1 + (N - df + 0.5) / (df + 0.5)) ไม่ใช้ full-text search ของ Postgres เพราะ ts_rank ไม่มี idf
     * (คำที่เจอทุก chunk อย่าง "สาขา" จะได้น้ำหนักเท่าคำหายากอย่าง "02")
     */
    private static final String HYBRID = """
            , vector_ranked AS (
                SELECT id, row_number() OVER (ORDER BY embedding <=> CAST(:query AS vector), id) AS rank
                FROM visible
                ORDER BY rank
                LIMIT :candidates
            ), terms AS (
                SELECT DISTINCT term FROM unnest(string_to_array(:keywords, ' ')) AS term WHERE term <> ''
            ), docs AS (
                SELECT id, string_to_array(content_tokens, ' ') AS tokens FROM visible
            ), stats AS (
                SELECT count(*) AS n, greatest(avg(cardinality(tokens)), 1) AS avgdl FROM docs
            ), tf AS (
                SELECT d.id, t.term, count(*) AS f, cardinality(d.tokens) AS dl
                FROM docs d
                CROSS JOIN LATERAL unnest(d.tokens) AS u(token)
                JOIN terms t ON t.term = u.token
                GROUP BY d.id, t.term, cardinality(d.tokens)
            ), df AS (
                SELECT term, count(*) AS df FROM tf GROUP BY term
            ), keyword_ranked AS (
                SELECT tf.id,
                       row_number() OVER (ORDER BY sum(
                           ln(1 + (s.n - df.df + 0.5) / (df.df + 0.5))
                           * tf.f * 2.2 / (tf.f + 1.2 * (0.25 + 0.75 * tf.dl / s.avgdl))
                       ) DESC, tf.id) AS rank
                FROM tf
                JOIN df ON df.term = tf.term
                CROSS JOIN stats s
                GROUP BY tf.id
                ORDER BY rank
                LIMIT :candidates
            )
            SELECT v.id, v.document_id, v.filename, v.page_number, v.content,
                   1 - (v.embedding <=> CAST(:query AS vector)) AS score,
                   k.rank AS keyword_rank
            FROM visible v
            LEFT JOIN vector_ranked vr ON vr.id = v.id
            LEFT JOIN keyword_ranked k ON k.id = v.id
            WHERE vr.id IS NOT NULL OR k.id IS NOT NULL
            ORDER BY coalesce(vr.rank <= :semanticTop, false) DESC,
                     CASE WHEN vr.rank <= :semanticTop THEN vr.rank END,
                     CASE WHEN CAST(:keywordFill AS boolean) THEN k.rank END,
                     coalesce(1.0 / (:rrfK + vr.rank), 0) + coalesce(:keywordWeight / (:rrfK + k.rank), 0) DESC,
                     score DESC, v.id
            LIMIT :limit
            """;

    private static SearchHit toHit(ResultSet rs, int rowNum) throws SQLException {
        return new SearchHit(
                rs.getLong("id"),
                rs.getObject("document_id", UUID.class),
                rs.getString("filename"),
                rs.getInt("page_number"),
                rs.getString("content"),
                rs.getDouble("score"),
                rs.getObject("keyword_rank") == null ? null : rs.getInt("keyword_rank"));
    }
}
