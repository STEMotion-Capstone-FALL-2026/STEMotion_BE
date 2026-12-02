package com.stemotion.domain.production.service;

import com.stemotion.core.exception.ApiException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Every theme of the producer's picker is stored as chosen, so the render draws the previewed theme. */
class VisualThemesTest {

    @Test
    void acceptsEveryPickerThemeIncludingTheNotebook() {
        for (String theme : new String[]{"default", "cyber", "emerald", "sunset", "academic",
                "chalkboard", "daylight", "blueprint", "solar", "notebook"}) {
            assertThat(VisualThemes.require(theme)).isEqualTo(theme);
        }
        assertThat(VisualThemes.ALL).hasSize(10);
    }

    @Test
    void rejectsAnUnknownTheme() {
        assertThatThrownBy(() -> VisualThemes.require("neon"))
            .isInstanceOf(ApiException.class).hasMessageContaining("notebook");
    }
}
