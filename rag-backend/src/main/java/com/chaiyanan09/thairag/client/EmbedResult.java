package com.chaiyanan09.thairag.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** คำตอบจาก POST /embed ของ model service (keywords มีเมื่อขอ และเป็น null ถ้า model service รุ่นเก่า) */
@JsonIgnoreProperties(ignoreUnknown = true)
public record EmbedResult(String model, int dim, List<float[]> vectors, List<List<String>> keywords) {
}
