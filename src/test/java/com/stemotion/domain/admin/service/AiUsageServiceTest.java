package com.stemotion.domain.admin.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.admin.repository.AiUsageRepository;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiUsageServiceTest {
    final AiUsageRepository repository = mock(AiUsageRepository.class);
    final AiUsageService service = new AiUsageService(repository, "Asia/Ho_Chi_Minh");

    @Test void failuresSayWhetherTheProviderWasReached() {
        var down = AiUsageService.failureRow("AI_SERVICE_UNAVAILABLE", null, 15L, "2026-11-29 06:57:16");
        assertThat(down.providerReached()).isEqualTo(AiUsageService.ProviderReached.NO);
        assertThat(down.label()).contains("AI service");
        var provider = AiUsageService.failureRow("AI_PROVIDER_FAILED", "OPENAI_BAD_REQUEST", 26L, null);
        assertThat(provider.providerReached()).isEqualTo(AiUsageService.ProviderReached.MAYBE);
        assertThat(provider.providerCode()).isEqualTo("OPENAI_BAD_REQUEST");
        assertThat(AiUsageService.failureRow("AI_INVALID_OUTPUT", null, 1L, null).providerReached())
            .isEqualTo(AiUsageService.ProviderReached.YES);
        assertThat(AiUsageService.failureRow("SOMETHING_NEW", null, null, null).calls()).isZero();
    }

    @Test void summaryReportsSuccessRateFailuresAndModels() {
        var totals = mock(AiUsageRepository.OutcomeTotals.class);
        when(totals.getTotal()).thenReturn(51L);
        when(totals.getSucceeded()).thenReturn(6L);
        when(totals.getFailed()).thenReturn(45L);
        when(repository.outcomes(any(), any())).thenReturn(totals);
        var failure = mock(AiUsageRepository.FailureGroup.class);
        when(failure.getCode()).thenReturn("AI_PROVIDER_FAILED");
        when(failure.getCalls()).thenReturn(29L);
        when(repository.failures(any(), any())).thenReturn(List.of(failure));
        when(repository.modelTotals(any(), any())).thenReturn(List.of());

        var summary = service.summary(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 29));

        assertThat(summary.successRatePercent()).isEqualTo(11.8);
        assertThat(summary.failed()).isEqualTo(45);
        assertThat(summary.pending()).isZero();
        assertThat(summary.failures()).singleElement().satisfies(f -> {
            assertThat(f.calls()).isEqualTo(29);
            assertThat(f.providerReached()).isEqualTo(AiUsageService.ProviderReached.MAYBE);
        });
        assertThat(summary.timezone()).isEqualTo("Asia/Ho_Chi_Minh");
    }

    @Test void emptyRangeHasNoRateAndBadRangesAreRefused() {
        when(repository.failures(any(), any())).thenReturn(List.of());
        when(repository.modelTotals(any(), any())).thenReturn(List.of());
        assertThat(service.summary(null, null).successRatePercent()).isNull();
        assertThatThrownBy(() -> service.summary(LocalDate.of(2026, 11, 29), LocalDate.of(2026, 11, 1)))
            .isInstanceOf(ApiException.class);
    }
}
