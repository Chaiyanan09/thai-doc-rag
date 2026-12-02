package com.chaiyanan09.thairag.auth;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class AppOidcUserServiceTest {

    @Test
    void parsesAllowlistIgnoringCaseAndBlanks() {
        assertThat(AppOidcUserService.parseEmails(" A@x.com, ,b@y.com ")).containsExactlyInAnyOrder("a@x.com", "b@y.com");
        assertThat(AppOidcUserService.parseEmails("")).isEmpty();
    }

    @Test
    void emptyAllowlistLetsEveryoneIn() {
        assertThat(AppOidcUserService.isAllowed("anyone@gmail.com", Set.of())).isTrue();
    }

    @Test
    void allowlistIsCaseInsensitive() {
        Set<String> allowed = Set.of("me@gmail.com");
        assertThat(AppOidcUserService.isAllowed("Me@Gmail.com", allowed)).isTrue();
        assertThat(AppOidcUserService.isAllowed("other@gmail.com", allowed)).isFalse();
    }

    @Test
    void loginErrorCodeSentToTheBrowserIsSanitized() {
        var notAllowed = new OAuth2AuthenticationException(new OAuth2Error("not_allowed", "x", null), "x");
        var weird = new OAuth2AuthenticationException(new OAuth2Error("<b>&x=1", "x", null), "x");
        assertThat(SecurityConfig.errorCode(notAllowed)).isEqualTo("not_allowed");
        assertThat(SecurityConfig.errorCode(weird)).isEqualTo("bx");
        assertThat(SecurityConfig.homeUrl("http://localhost:3001//")).isEqualTo("http://localhost:3001/");
    }
}
