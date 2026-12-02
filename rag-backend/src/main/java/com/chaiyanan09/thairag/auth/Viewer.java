package com.chaiyanan09.thairag.auth;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * ใครเป็นคนเรียก API
 *
 * @param userId ผู้ใช้ที่ login ด้วย Google หรือ null ถ้าเป็นสคริปต์ที่ใช้ API key (เช่น eval)
 * @param email  อีเมลของผู้ใช้ หรือ "api-key"
 */
public record Viewer(UUID userId, String email) {

    /** สคริปต์ที่ใช้ API key: เห็นและแก้ได้เฉพาะเอกสารกลาง (owner_id = NULL) และไม่ถูกจำกัดจำนวนคำถาม */
    public static final Viewer SERVICE = new Viewer(null, "api-key");

    public boolean isService() {
        return userId == null;
    }

    /** เอกสารที่ viewer นี้เห็นได้: เอกสารกลางเสมอ และเอกสารของตัวเองถ้าเป็นผู้ใช้ */
    public boolean canRead(UUID ownerId) {
        return ownerId == null || ownerId.equals(userId);
    }

    /** ลบได้เฉพาะเอกสารของตัวเอง ส่วนเอกสารกลางลบได้เฉพาะสคริปต์ที่ใช้ API key */
    public boolean canDelete(UUID ownerId) {
        return isService() ? ownerId == null : userId.equals(ownerId);
    }

    public static Viewer from(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof AppUser user) {
            return new Viewer(user.getUserId(), user.getEmail());
        }
        if (authentication instanceof ApiKeyAuthentication) {
            return SERVICE;
        }
        throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "กรุณาเข้าสู่ระบบ");
    }
}
