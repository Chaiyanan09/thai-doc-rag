package com.chaiyanan09.thairag.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;

/**
 * Login ด้วย Google แบบ server-side (OAuth2 authorization code + OpenID Connect):
 * client secret อยู่ที่ backend เท่านั้น หน้าเว็บไม่เคยเห็น token ของ Google จำผู้ใช้ด้วย session cookie (HttpOnly)
 *
 * หน้าเว็บ (Next.js) ส่งต่อ /api, /oauth2 และ /login/oauth2 มาที่ backend (ดู rag-frontend/next.config.ts)
 * เบราว์เซอร์จึงเห็นทุกอย่างเป็น origin เดียว (http://localhost:3001) cookie ใช้ได้โดยไม่ต้องตั้ง CORS
 *
 * - /api/health เปิดให้ทุกคน ส่วน /api/** อื่นต้อง login (หรือส่ง X-API-KEY) ไม่อย่างนั้นได้ 401
 * - CSRF: cookie XSRF-TOKEN + header X-XSRF-TOKEN (แบบ SPA) ยกเว้นคำขอที่ใช้ API key เพราะไม่ได้ใช้ cookie
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            AppOidcUserService oidcUserService,
                                            @Value("${app.public-url}") String publicUrl,
                                            @Value("${app.auth.api-key:}") String apiKey,
                                            @Value("${spring.security.oauth2.client.registration.google.client-id:}") String googleClientId)
            throws Exception {
        String home = homeUrl(publicUrl);
        ApiKeyAuthenticationFilter apiKeyFilter = new ApiKeyAuthenticationFilter(apiKey);
        if (googleClientId.isBlank() || googleClientId.equals("not-set")) {
            log.warn("GOOGLE_CLIENT_ID is not set in rag-backend/.env: login with Google will fail");
        }
        log.info("Auth: public URL {}, API key {}", home, apiKeyFilter.enabled() ? "enabled" : "disabled");

        http
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/health").permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .oauth2Login(login -> login
                        .userInfoEndpoint(userInfo -> userInfo.oidcUserService(oidcUserService))
                        .defaultSuccessUrl(home, true)
                        .failureHandler((request, response, exception) ->
                                response.sendRedirect(home + "?login_error=" + errorCode(exception))))
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .csrf(csrf -> {
                    csrf.spa();
                    csrf.ignoringRequestMatchers(request -> request.getHeader(ApiKeyAuthenticationFilter.HEADER) != null);
                })
                // API ตอบ 401 แทนการ redirect ไปหน้า login ให้หน้าเว็บตัดสินใจเองว่าจะแสดงปุ่ม login
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .addFilterBefore(apiKeyFilter, AnonymousAuthenticationFilter.class);
        return http.build();
    }

    static String homeUrl(String publicUrl) {
        return publicUrl.strip().replaceAll("/+$", "") + "/";
    }

    /** ส่งกลับไปหน้าเว็บเฉพาะรหัสสั้นๆ (a-z และ _) ไม่ส่งข้อความ error ดิบ */
    static String errorCode(AuthenticationException exception) {
        if (exception instanceof OAuth2AuthenticationException oauth) {
            String code = oauth.getError().getErrorCode().replaceAll("[^a-z_]", "");
            if (!code.isEmpty()) {
                return code;
            }
        }
        return "login_failed";
    }
}
