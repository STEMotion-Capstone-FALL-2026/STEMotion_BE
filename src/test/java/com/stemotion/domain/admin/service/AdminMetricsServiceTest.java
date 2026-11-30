package com.stemotion.domain.admin.service;

import com.stemotion.core.enums.StemEnums.RenderStatus;
import com.stemotion.domain.production.entity.RenderJob;
import com.stemotion.domain.production.repository.RenderJobRepository;
import com.stemotion.domain.project.repository.ClipProjectRepository;
import com.stemotion.domain.script.repository.SceneRepository;
import com.stemotion.domain.script.repository.ScriptVersionRepository;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.List;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdminMetricsServiceTest {
    final RenderJobRepository jobs = mock(RenderJobRepository.class);
    final ClipProjectRepository projects = mock(ClipProjectRepository.class);
    final ScriptVersionRepository versions = mock(ScriptVersionRepository.class);
    final SceneRepository scenes = mock(SceneRepository.class);
    final com.stemotion.domain.ai.repository.AiRequestRepository requests = mock(com.stemotion.domain.ai.repository.AiRequestRepository.class);
    final com.stemotion.domain.collab.service.AiSettingsService settings = mock(com.stemotion.domain.collab.service.AiSettingsService.class);
    final AdminMetricsService service = new AdminMetricsService(jobs, projects, versions, scenes, requests, settings);

    @Test void contentCountsDoNotInventProviderUsageOrCost() {
        var totals = mock(com.stemotion.domain.ai.repository.AiRequestRepository.UsageTotals.class);
        when(requests.usageTotals()).thenReturn(totals);
        when(requests.usageTotalsSince(any())).thenReturn(totals);
        when(totals.getCalls()).thenReturn(3L);
        when(totals.getTokens()).thenReturn(42L);
        when(versions.count()).thenReturn(100L);
        when(scenes.count()).thenReturn(500L);
        var usage = service.collectOverview().aiUsage();
        assertThat(usage.totalScriptVersions()).isEqualTo(100);
        assertThat(usage.totalScenesGenerated()).isEqualTo(500);
        assertThat(usage.estimatedAiCalls()).isEqualTo(3);
        assertThat(usage.avgLatencyMs()).isZero();
        assertThat(usage.estimatedTokensUsed()).isEqualTo(42);
        assertThat(usage.estimatedCostUsd()).isNull();
        assertThat(usage.monthlyBudgetUsd()).isNull();
        assertThat(usage.ttsProvider()).isNull();
        assertThat(usage.modelName()).isEqualTo(AdminMetricsService.NO_RECENT_MODEL);
        assertThat(usage.modelMix()).isEmpty();
        assertThat(usage.allTimeAiCalls()).isEqualTo(3);
    }

    @Test void cardShowsThisMonthAgainstTheConfiguredBudgetAndTheModelsReallyUsed() {
        var month = totals(51, 96_000L, "0.0961");
        var lifetime = totals(150, 300_000L, "0.5030");
        when(requests.usageTotalsSince(any())).thenReturn(month);
        when(requests.usageTotals()).thenReturn(lifetime);
        when(requests.countByCreatedAtGreaterThanEqualAndCallStatus(any(), eq(com.stemotion.domain.ai.entity.AiRequest.CallStatus.FAILED))).thenReturn(45L);
        // Build the row mocks first: stubbing inside another when(...) is an unfinished stubbing.
        var rows = List.of(model("gpt-4.1-2025-04-14", 3, "0.0945"), model("gpt-4o-mini-2024-07-18", 3, "0.0016"));
        when(requests.modelTotalsSince(any(), eq(com.stemotion.domain.ai.entity.AiRequest.CallStatus.SUCCEEDED))).thenReturn(rows);
        var configured = com.stemotion.domain.collab.entity.AiProviderSettings.builder().build();
        configured.setMonthlyBudgetUsd(new java.math.BigDecimal("5.00"));
        when(settings.current()).thenReturn(configured);

        var usage = service.collectOverview().aiUsage();

        assertThat(usage.estimatedCostUsd()).isEqualTo(0.0961);
        assertThat(usage.allTimeCostUsd()).isEqualTo(0.503);
        assertThat(usage.monthlyBudgetUsd()).isEqualTo(5.0);
        assertThat(usage.budgetPeriodStart().getDayOfMonth()).isEqualTo(1);
        assertThat(usage.failedAiCalls()).isEqualTo(45);
        assertThat(usage.modelName()).isEqualTo("gpt-4.1 \u00b7 gpt-4o-mini (OpenAI)");
        assertThat(usage.modelMix()).extracting(m -> m.costSharePercent()).containsExactly(98.3, 1.7);
        assertThat(usage.modelMix()).extracting(m -> m.provider()).containsOnly("OpenAI");
    }

    @Test void modelLabelGroupsProvidersAndUnpricedModelsHaveNoShare() {
        var mix = AdminMetricsService.modelMix(List.of(
            model("gpt-4.1-2025-04-14", 2, "0.0100"), model("gemini-3.5-flash-lite", 1, null)));
        assertThat(mix.get(1).costSharePercent()).isNull();
        assertThat(AdminMetricsService.modelLabel(mix)).isEqualTo("gpt-4.1 (OpenAI) + gemini-3.5-flash-lite (Google Gemini)");
    }

    private static com.stemotion.domain.ai.repository.AiRequestRepository.UsageTotals totals(long calls, Long tokens, String cost) {
        var t = mock(com.stemotion.domain.ai.repository.AiRequestRepository.UsageTotals.class);
        when(t.getCalls()).thenReturn(calls);
        when(t.getTokens()).thenReturn(tokens);
        when(t.getCost()).thenReturn(cost == null ? null : new java.math.BigDecimal(cost));
        return t;
    }

    private static com.stemotion.domain.ai.repository.AiRequestRepository.ModelTotals model(String name, long calls, String cost) {
        var m = mock(com.stemotion.domain.ai.repository.AiRequestRepository.ModelTotals.class);
        when(m.getModel()).thenReturn(name);
        when(m.getCalls()).thenReturn(calls);
        when(m.getCost()).thenReturn(cost == null ? null : new java.math.BigDecimal(cost));
        return m;
    }

    @Test void historicalJobsDoNotBecomeTodaysCompletions() {
        var old = RenderJob.builder().status(RenderStatus.COMPLETED).build();
        old.setUpdatedAt(LocalDateTime.now().minusDays(1));
        when(jobs.findAll()).thenReturn(List.of(old));
        var metrics = service.collect();
        assertThat(metrics.completedToday()).isZero();
        assertThat(metrics.failedToday()).isZero();
        assertThat(metrics.successRate()).isEqualTo(-1d);
    }
}
