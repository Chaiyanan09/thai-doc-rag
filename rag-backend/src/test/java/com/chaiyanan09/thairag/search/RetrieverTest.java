package com.chaiyanan09.thairag.search;

import com.chaiyanan09.thairag.auth.Viewer;
import com.chaiyanan09.thairag.chunk.ChunkRepository;
import com.chaiyanan09.thairag.chunk.SearchHit;
import com.chaiyanan09.thairag.client.ModelServiceClient;
import com.chaiyanan09.thairag.client.QueryEmbedding;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetrieverTest {

    /** จำว่าค้นด้วยอะไร แทนการต่อฐานข้อมูลจริง */
    static class RecordingChunks extends ChunkRepository {
        List<String> keywords;
        Fusion fusion;

        RecordingChunks() {
            super(new JdbcTemplate());
        }

        @Override
        public List<SearchHit> search(float[] queryVector, List<String> keywords, int limit,
                                      Collection<UUID> documentIds, Viewer viewer, Fusion fusion) {
            this.keywords = keywords;
            this.fusion = fusion;
            return List.of();
        }
    }

    static class FakeModelService extends ModelServiceClient {
        boolean askedForKeywords;

        FakeModelService() {
            super("http://localhost:1", "", 1);
        }

        @Override
        public List<float[]> embed(List<String> texts) {
            return List.of(new float[]{1f});
        }

        @Override
        public QueryEmbedding embedQuery(String text) {
            askedForKeywords = true;
            return new QueryEmbedding(new float[]{1f}, List.of("รหัส", "m", "02"));
        }
    }

    private final RecordingChunks chunks = new RecordingChunks();
    private final FakeModelService modelService = new FakeModelService();

    @Test
    void hybridSearchesWithTheQuestionKeywords() {
        var retriever = new Retriever(chunks, modelService, "hybrid", 1.0, 60, 1, 50);

        retriever.retrieve("รหัสสาขา M02 คือสาขาอะไร", 5, List.of(), Viewer.SERVICE);

        assertThat(modelService.askedForKeywords).isTrue();
        assertThat(chunks.keywords).containsExactly("รหัส", "m", "02");
        // 4 อันดับแรกจากการค้นตามความหมาย + 1 ช่องจากการค้นแบบ keyword
        assertThat(chunks.fusion).isEqualTo(ChunkRepository.Fusion.keywordSlots(50, 4));
    }

    @Test
    void vectorModeSendsNoKeywords() {
        var retriever = new Retriever(chunks, modelService, "vector", 1.0, 60, 1, 50);

        retriever.retrieve("รหัสสาขา M02 คือสาขาอะไร", 5, List.of(), Viewer.SERVICE);

        assertThat(modelService.askedForKeywords).isFalse();
        assertThat(chunks.keywords).isEmpty();
    }

    @Test
    void requestCanOverrideTheConfiguredSettings() {
        var retriever = new Retriever(chunks, modelService, "vector", 1.0, 60, 1, 50);

        retriever.retrieve("คำถาม", 5, List.of(), Viewer.SERVICE, retriever.defaults().with("HYBRID", null, null, 2));
        assertThat(chunks.keywords).isNotEmpty();
        assertThat(chunks.fusion).isEqualTo(ChunkRepository.Fusion.keywordSlots(50, 3));

        retriever.retrieve("คำถาม", 5, List.of(), Viewer.SERVICE, retriever.defaults().with("rrf", 0.5, null, null));
        assertThat(chunks.fusion).isEqualTo(ChunkRepository.Fusion.rrf(50, 60, 0.5));
    }

    @Test
    void invalidSettingsAreRejected() {
        assertThatThrownBy(() -> new Retriever(chunks, modelService, "bm25", 1.0, 60, 1, 50))
                .isInstanceOf(IllegalArgumentException.class);
        var defaults = new Retriever(chunks, modelService, "hybrid", 1.0, 60, 1, 50).defaults();
        assertThatThrownBy(() -> defaults.with(null, -1.0, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> defaults.with(null, null, 0, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> defaults.with(null, null, null, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
