package com.chaiyanan09.thairag.auth;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.io.Serial;
import java.util.List;

/** ผลการยืนยันตัวตนด้วย header X-API-KEY (ใช้กับสคริปต์ eval ไม่ใช่ผู้ใช้) */
public final class ApiKeyAuthentication extends AbstractAuthenticationToken {

    @Serial
    private static final long serialVersionUID = 1L;

    public ApiKeyAuthentication() {
        super(List.of(new SimpleGrantedAuthority("ROLE_SERVICE")));
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Object getPrincipal() {
        return "api-key";
    }
}
