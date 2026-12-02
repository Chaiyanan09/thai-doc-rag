package com.chaiyanan09.thairag.auth;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

class ApiKeyAuthenticationFilterTest {

    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/documents");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void requestWithoutHeaderPassesThroughUnauthenticated() throws Exception {
        new ApiKeyAuthenticationFilter("secret").doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void correctKeyAuthenticatesAsService() throws Exception {
        request.addHeader(ApiKeyAuthenticationFilter.HEADER, "secret");
        new ApiKeyAuthenticationFilter("secret").doFilter(request, response, chain);

        assertThat(chain.getRequest()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isInstanceOf(ApiKeyAuthentication.class);
    }

    @Test
    void wrongKeyStopsTheRequestWith401() throws Exception {
        request.addHeader(ApiKeyAuthenticationFilter.HEADER, "guess");
        new ApiKeyAuthenticationFilter("secret").doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    void keyNotConfiguredNeverAuthenticates() throws Exception {
        request.addHeader(ApiKeyAuthenticationFilter.HEADER, "");
        new ApiKeyAuthenticationFilter("").doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();
    }
}
