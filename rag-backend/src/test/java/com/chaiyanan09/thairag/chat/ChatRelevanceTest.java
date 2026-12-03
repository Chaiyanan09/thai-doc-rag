package com.chaiyanan09.thairag.chat;

import com.chaiyanan09.thairag.chunk.SearchHit;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ChatRelevanceTest {

    private static SearchHit hit(double score, Integer keywordRank) {
        return new SearchHit(1, UUID.randomUUID(), "a.pdf", 1, "text", score, keywordRank);
    }

    @Test
    void similarEnoughChunksAreSentToTheLlm() {
        assertThat(ChatService.isRelevant(hit(0.40, null), 0.35, 5)).isTrue();
        assertThat(ChatService.isRelevant(hit(0.30, null), 0.35, 5)).isFalse();
    }

    @Test
    void lowSimilarityChunksPassWhenTheyAreTopKeywordMatches() {
        assertThat(ChatService.isRelevant(hit(0.30, 1), 0.35, 5)).isTrue();
        assertThat(ChatService.isRelevant(hit(0.30, 5), 0.35, 5)).isTrue();
        assertThat(ChatService.isRelevant(hit(0.30, 6), 0.35, 5)).isFalse();
    }
}
