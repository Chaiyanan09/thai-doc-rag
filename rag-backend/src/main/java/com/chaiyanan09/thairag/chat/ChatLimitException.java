package com.chaiyanan09.thairag.chat;

/** ผู้ใช้ถามครบโควตาใน 24 ชั่วโมงแล้ว (กันไม่ให้โควตา Typhoon API key ของเราหมด) ตอบเป็น HTTP 429 */
public class ChatLimitException extends RuntimeException {

    public ChatLimitException(String message) {
        super(message);
    }
}
