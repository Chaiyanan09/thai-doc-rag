package com.chaiyanan09.thairag.client;

import java.util.List;

/** คำถามที่แปลงแล้ว: vector สำหรับค้นตามความหมาย และคำสำคัญ (ตัดคำแบบเดียวกับ chunk) สำหรับค้นแบบ keyword */
public record QueryEmbedding(float[] vector, List<String> keywords) {
}
