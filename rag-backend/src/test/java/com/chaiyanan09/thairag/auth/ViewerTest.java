package com.chaiyanan09.thairag.auth;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ViewerTest {

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final Viewer viewer = new Viewer(alice, "alice@example.com");

    @Test
    void userReadsSharedAndOwnDocumentsOnly() {
        assertThat(viewer.canRead(null)).isTrue();
        assertThat(viewer.canRead(alice)).isTrue();
        assertThat(viewer.canRead(bob)).isFalse();
    }

    @Test
    void userDeletesOwnDocumentsOnly() {
        assertThat(viewer.canDelete(alice)).isTrue();
        assertThat(viewer.canDelete(null)).isFalse();
        assertThat(viewer.canDelete(bob)).isFalse();
    }

    @Test
    void apiKeySeesAndDeletesSharedDocumentsOnly() {
        assertThat(Viewer.SERVICE.isService()).isTrue();
        assertThat(Viewer.SERVICE.canRead(null)).isTrue();
        assertThat(Viewer.SERVICE.canRead(alice)).isFalse();
        assertThat(Viewer.SERVICE.canDelete(null)).isTrue();
        assertThat(Viewer.SERVICE.canDelete(alice)).isFalse();
    }

    @Test
    void apiKeyAuthenticationBecomesServiceViewer() {
        assertThat(Viewer.from(new ApiKeyAuthentication())).isEqualTo(Viewer.SERVICE);
    }

    @Test
    void noAuthenticationIsUnauthorized() {
        assertThatThrownBy(() -> Viewer.from(null)).isInstanceOf(ResponseStatusException.class);
    }
}
