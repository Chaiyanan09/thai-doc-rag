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
     * หา chunk ที่ความหมายใกล้คำถามที่สุด (<=> คือ cosine distance) เฉพาะเอกสารที่ viewer เห็นได้:
     * เอกสารกลาง (owner_id IS NULL) และเอกสารของตัวเอง ถ้าส่ง documentIds มา (ไฟล์ที่แนบในแชท) จะค้นเฉพาะไฟล์เหล่านั้น
     * โดย id ของคนอื่นที่แอบส่งมาจะถูกตัดทิ้งด้วยเงื่อนไขเดียวกัน
     *
     * ใช้ CTE แบบ MATERIALIZED ดึง chunk ที่เห็นได้ออกมาก่อนแล้วเรียงระยะแบบตรงตัว เพราะถ้าใช้ HNSW index ตรงๆ
     * Postgres จะหาเพื่อนบ้านจากทุกเอกสารของทุกคนก่อนแล้วค่อยกรอง เอกสารของเราอาจโดนกรองจนเหลือไม่ถึง k ชิ้น
     * (ผู้ใช้คนหนึ่งมีไม่กี่พันชิ้น เรียงตรงตัวยังเร็ว ถ้าโตกว่านี้ใช้ hnsw.iterative_scan ของ pgvector 0.8 แทน)
     */
    public List<SearchHit> search(float[] queryVector, int limit, Collection<UUID> documentIds, Viewer viewer) {
        boolean scoped = documentIds != null && !documentIds.isEmpty();
        String sql = """
                WITH visible AS MATERIALIZED (
                    SELECT c.id, c.document_id, d.filename, c.page_number, c.content, c.embedding
                    FROM chunks c
                    JOIN documents d ON d.id = c.document_id
                    WHERE d.status = 'READY'
                      AND %s
                      %s
                )
                SELECT id, document_id, filename, page_number, content,
                       1 - (embedding <=> CAST(:query AS vector)) AS score
                FROM visible
                ORDER BY embedding <=> CAST(:query AS vector)
                LIMIT :limit
                """.formatted(
                viewer.isService() ? "d.owner_id IS NULL" : "(d.owner_id IS NULL OR d.owner_id = :owner)",
                scoped ? "AND c.document_id IN (:documentIds)" : "");
        var statement = client.sql(sql)
                .param("query", PgVector.format(queryVector))
                .param("limit", limit);
        if (!viewer.isService()) {
            statement = statement.param("owner", viewer.userId());
        }
        if (scoped) {
            statement = statement.param("documentIds", List.copyOf(documentIds));
        }
        return statement.query(ChunkRepository::toHit).list();
    }

    private static SearchHit toHit(ResultSet rs, int rowNum) throws SQLException {
        return new SearchHit(
                rs.getLong("id"),
                rs.getObject("document_id", UUID.class),
                rs.getString("filename"),
                rs.getInt("page_number"),
                rs.getString("content"),
                rs.getDouble("score"));
    }
}
