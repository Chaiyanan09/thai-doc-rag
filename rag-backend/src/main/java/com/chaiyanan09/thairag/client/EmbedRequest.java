package com.chaiyanan09.thairag.client;

import java.util.List;

/** keywords = true ให้ model service คืนคำสำคัญของแต่ละข้อความด้วย (ใช้กับคำถาม สำหรับค้นแบบ keyword) */
public record EmbedRequest(List<String> texts, boolean keywords) {

    public EmbedRequest(List<String> texts) {
        this(texts, false);
    }
}
