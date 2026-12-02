package com.chaiyanan09.thairag.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * หลัง Google ยืนยันตัวตนแล้ว: ตรวจอีเมล (ต้องยืนยันแล้ว และอยู่ใน allowlist ถ้าตั้งไว้)
 * แล้วบันทึกผู้ใช้ลงตาราง users และคืน AppUser ที่มี id ของเรา
 */
@Service
public class AppOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    /** รหัส error ที่ส่งกลับไปหน้าเว็บใน ?login_error= */
    public static final String EMAIL_NOT_VERIFIED = "email_not_verified";
    public static final String NOT_ALLOWED = "not_allowed";

    private static final Logger log = LoggerFactory.getLogger(AppOidcUserService.class);

    private final OidcUserService google = new OidcUserService();
    private final UserRepository users;
    private final Set<String> allowedEmails;

    public AppOidcUserService(UserRepository users, @Value("${app.auth.allowed-emails:}") String allowedEmails) {
        this.users = users;
        this.allowedEmails = parseEmails(allowedEmails);
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) throws OAuth2AuthenticationException {
        OidcUser user = google.loadUser(request);
        String email = user.getEmail();
        if (email == null || !Boolean.TRUE.equals(user.getEmailVerified())) {
            throw error(EMAIL_NOT_VERIFIED, "อีเมลของบัญชี Google นี้ยังไม่ได้ยืนยัน");
        }
        if (!isAllowed(email, allowedEmails)) {
            log.info("Login rejected (not in APP_ALLOWED_EMAILS): {}", email);
            throw error(NOT_ALLOWED, "บัญชีนี้ไม่ได้รับอนุญาตให้ใช้งาน");
        }
        var id = users.upsert(user.getSubject(), email, user.getFullName(), user.getPicture());
        log.info("Login: {} ({})", email, id);
        return new AppUser(id, user);
    }

    /** allowlist ว่าง = ทุกบัญชี Google เข้าได้ */
    static boolean isAllowed(String email, Set<String> allowedEmails) {
        return allowedEmails.isEmpty() || allowedEmails.contains(email.strip().toLowerCase(Locale.ROOT));
    }

    static Set<String> parseEmails(String csv) {
        if (csv == null) {
            return Set.of();
        }
        return Arrays.stream(csv.split(","))
                .map(s -> s.strip().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static OAuth2AuthenticationException error(String code, String description) {
        return new OAuth2AuthenticationException(new OAuth2Error(code, description, null), description);
    }
}
