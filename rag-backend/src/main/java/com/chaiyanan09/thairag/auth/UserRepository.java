package com.chaiyanan09.thairag.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Objects;
import java.util.UUID;

@Repository
public class UserRepository {

    private final JdbcClient client;

    public UserRepository(JdbcTemplate jdbc) {
        this.client = JdbcClient.create(jdbc);
    }

    /** สร้างผู้ใช้ตอน login ครั้งแรก ครั้งต่อไปอัปเดตชื่อ/รูป/อีเมลตาม Google แล้วคืน id เดิม (อ้างอิงด้วย sub ไม่ใช่อีเมล) */
    public UUID upsert(String googleSub, String email, String name, String pictureUrl) {
        String sql = """
                INSERT INTO users (google_sub, email, name, picture_url)
                VALUES (:sub, :email, :name, :picture)
                ON CONFLICT (google_sub) DO UPDATE
                    SET email = EXCLUDED.email, name = EXCLUDED.name,
                        picture_url = EXCLUDED.picture_url, last_login_at = now()
                RETURNING id
                """;
        return client.sql(sql)
                .param("sub", googleSub)
                .param("email", email)
                .param("name", Objects.requireNonNullElse(name, email))
                .param("picture", Objects.requireNonNullElse(pictureUrl, ""))
                .query(UUID.class)
                .single();
    }
}
