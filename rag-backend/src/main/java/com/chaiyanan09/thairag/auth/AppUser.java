package com.chaiyanan09.thairag.auth;

import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.io.Serial;
import java.util.Objects;
import java.util.UUID;

/** ผู้ใช้ที่ login ด้วย Google พร้อม id ในตาราง users ของเรา (เก็บใน session ไม่ต้องค้นฐานข้อมูลทุกคำขอ) */
public class AppUser extends DefaultOidcUser {

    @Serial
    private static final long serialVersionUID = 1L;

    private final UUID userId;

    public AppUser(UUID userId, OidcUser google) {
        super(google.getAuthorities(), google.getIdToken(), google.getUserInfo(), "sub");
        this.userId = userId;
    }

    public UUID getUserId() {
        return userId;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof AppUser user && super.equals(other) && userId.equals(user.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), userId);
    }
}
