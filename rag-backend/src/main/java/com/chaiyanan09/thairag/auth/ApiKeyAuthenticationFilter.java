package com.chaiyanan09.thairag.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * ถ้าคำขอมี header X-API-KEY ตรงกับ app.auth.api-key ให้ถือว่าเป็นสคริปต์ (Viewer.SERVICE) โดยไม่ต้อง login
 * ไม่ได้ตั้งค่า key ไว้ = ปิดความสามารถนี้ และคำขอที่ส่ง key ผิดจะได้ 401 ทันที ไม่ตกไปเป็นผู้ใช้ทั่วไป
 *
 * ไม่ทำเป็น @Component เพราะ Spring Boot จะลงทะเบียน filter ซ้ำนอก security chain
 */
public class ApiKeyAuthenticationFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-API-KEY";

    private final byte[] apiKey;

    public ApiKeyAuthenticationFilter(String apiKey) {
        this.apiKey = apiKey == null ? new byte[0] : apiKey.strip().getBytes(StandardCharsets.UTF_8);
    }

    public boolean enabled() {
        return apiKey.length > 0;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader(HEADER);
        if (header == null) {
            chain.doFilter(request, response);
            return;
        }
        if (!enabled() || !MessageDigest.isEqual(apiKey, header.strip().getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"message\":\"API key ไม่ถูกต้อง หรือ backend ไม่ได้ตั้ง APP_API_KEY\"}");
            return;
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new ApiKeyAuthentication());
        SecurityContextHolder.setContext(context);
        chain.doFilter(request, response);
    }
}
