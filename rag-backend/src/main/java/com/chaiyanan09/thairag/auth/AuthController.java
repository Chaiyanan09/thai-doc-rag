package com.chaiyanan09.thairag.auth;

import com.chaiyanan09.thairag.chat.ChatService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final ChatService chat;

    public AuthController(ChatService chat) {
        this.chat = chat;
    }

    /**
     * ผู้ใช้ที่ login อยู่ (ยังไม่ login ได้ 401) หน้าเว็บเรียกตอนเปิดเพื่อเลือกว่าจะแสดงหน้าแชทหรือปุ่ม login
     * และใช้เป็นจังหวะให้ backend เขียน cookie XSRF-TOKEN ใหม่หลัง login
     */
    @GetMapping("/me")
    public Me me(Authentication authentication, HttpServletRequest request) {
        if (request.getAttribute(CsrfToken.class.getName()) instanceof CsrfToken csrf) {
            csrf.getToken(); // โหลด token ที่ถูกเลื่อนไว้ ทำให้ cookie ถูกเขียนใน response นี้
        }
        Viewer viewer = Viewer.from(authentication);
        if (viewer.isService()) {
            return new Me(null, viewer.email(), "API key", "", 0, 0);
        }
        AppUser user = (AppUser) authentication.getPrincipal();
        return new Me(user.getUserId(), user.getEmail(), user.getFullName(), user.getPicture(),
                chat.dailyLimit(), chat.questionsInLastDay(user.getUserId()));
    }

    /**
     * @param dailyLimit     จำนวนคำถามสูงสุดใน 24 ชั่วโมง (0 = ไม่จำกัด)
     * @param questionsToday จำนวนคำถามที่ถามไปแล้วใน 24 ชั่วโมงที่ผ่านมา
     */
    public record Me(UUID id, String email, String name, String picture, int dailyLimit, int questionsToday) {
    }
}
