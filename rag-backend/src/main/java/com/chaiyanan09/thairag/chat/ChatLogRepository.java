package com.chaiyanan09.thairag.chat;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/** บันทึกทุกคำถาม-คำตอบลงตาราง chat_logs ไว้ดูย้อนหลังและวัดผลในสัปดาห์ 3 */
@Repository
public class ChatLogRepository {

    private final JdbcTemplate jdbc;

    public ChatLogRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** userId = null เมื่อถามผ่าน API key (eval) */
    public void insert(ChatReply reply, UUID userId) {
        Long[] sourceIds = reply.sources().stream().map(ChatReply.Source::chunkId).toArray(Long[]::new);
        Long[] citedIds = reply.sources().stream().filter(ChatReply.Source::cited).map(ChatReply.Source::chunkId).toArray(Long[]::new);
        String sql = """
                INSERT INTO chat_logs (question, answer, found, source_chunk_ids, cited_chunk_ids, model, retrieval_ms, llm_ms, user_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        jdbc.update(sql, ps -> {
            ps.setString(1, reply.question());
            ps.setString(2, reply.answer());
            ps.setBoolean(3, reply.found());
            ps.setArray(4, ps.getConnection().createArrayOf("bigint", sourceIds));
            ps.setArray(5, ps.getConnection().createArrayOf("bigint", citedIds));
            ps.setString(6, reply.model());
            ps.setInt(7, (int) reply.retrievalMs());
            ps.setInt(8, (int) reply.llmMs());
            ps.setObject(9, userId, Types.OTHER);
        });
    }

    /** จำนวนคำถามของผู้ใช้ในช่วงเวลาที่ผ่านมา (ใช้จำกัดโควตาต่อวัน) */
    public int countSince(UUID userId, Duration window) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM chat_logs WHERE user_id = ? AND created_at > ?",
                Integer.class, userId, Timestamp.from(Instant.now().minus(window)));
        return count == null ? 0 : count;
    }
}
