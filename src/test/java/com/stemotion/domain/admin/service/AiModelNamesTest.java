package com.stemotion.domain.admin.service;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class AiModelNamesTest {
    @Test void providersComeFromTheRecordedModelId() {
        assertThat(AiModelNames.provider("gpt-4.1-2025-04-14")).isEqualTo("OpenAI");
        assertThat(AiModelNames.provider("gpt-4o-mini-2024-07-18")).isEqualTo("OpenAI");
        assertThat(AiModelNames.provider("gemini-3.5-flash-lite")).isEqualTo("Google Gemini");
        assertThat(AiModelNames.provider("claude-opus-5-5")).isEqualTo("Anthropic");
        assertThat(AiModelNames.provider("whisper:small")).isEqualTo("Whisper (local)");
        assertThat(AiModelNames.provider("remote:grade")).isEqualTo("Unknown");
        assertThat(AiModelNames.provider(null)).isEqualTo("Unknown");
    }

    @Test void snapshotDatesAreDroppedForDisplay() {
        assertThat(AiModelNames.shortName("gpt-4o-mini-2024-07-18")).isEqualTo("gpt-4o-mini");
        assertThat(AiModelNames.shortName("gemini-3.5-flash-lite")).isEqualTo("gemini-3.5-flash-lite");
    }
}
