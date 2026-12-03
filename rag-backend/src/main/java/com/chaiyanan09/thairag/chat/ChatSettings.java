package com.chaiyanan09.thairag.chat;

/**
 * @param sourceFormat "plain" หรือ "tagged" (ดู PromptBuilder.SourceFormat)
 * @param searchMode   "vector" หรือ "hybrid" (ดู search.Retriever)
 */
public record ChatSettings(String model, int topK, double minScore, String sourceFormat, String promptVersion,
                           boolean verifyCitations, String searchMode, double keywordWeight, int rrfK,
                           int keywordSlots) {
}
