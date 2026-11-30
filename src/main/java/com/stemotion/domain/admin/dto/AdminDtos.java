package com.stemotion.domain.admin.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

public final class AdminDtos {

    private AdminDtos() {}

    /**
     * Mirrors the SystemMetrics interface consumed by the admin dashboard.
     * Percentages are 0-100; storage is in gigabytes.
     */
    public record SystemMetrics(
        double cpuUsage,
        double gpuUsage,
        double memoryUsage,
        long activeRenderJobs,
        long completedToday,
        double storageUsedGb,
        long failedToday,
        double successRate
    ) {}

    public record AdminRenderJobSummary(
        String id,
        String externalJobId,
        String projectId,
        String projectTitle,
        String subject,
        String requestedByName,
        String status,
        int progress,
        String stage,
        String resolution,
        int fps,
        String videoUrl,
        String errorMessage,
        int attemptCount,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
    ) {}

    /**
     * AI usage measured from ai_requests. The "estimated" names are kept for the dashboard contract:
     * calls, latency, tokens and cost cover the current budget month (since {@code budgetPeriodStart}),
     * the same window the monthly budget is enforced on. Lifetime totals are in the allTime* fields.
     * {@code modelName} lists the models that really answered in the last 30 days, not a configured default.
     * A null number means unknown (for example no price configured), never zero.
     */
    public record AiUsageStats(
        long totalProjects,
        long totalScriptVersions,
        long totalScenesGenerated,
        Long estimatedAiCalls,
        Long avgLatencyMs,
        Long estimatedTokensUsed,
        Double estimatedCostUsd,
        Double monthlyBudgetUsd,
        String modelName,
        String ttsProvider,
        LocalDate budgetPeriodStart,
        Long failedAiCalls,
        Long allTimeAiCalls,
        Long allTimeTokensUsed,
        Double allTimeCostUsd,
        List<AiModelUsage> modelMix
    ) {}

    /** One model's successful calls in a window, with its share of the known cost. */
    public record AiModelUsage(
        String model,
        String shortName,
        String provider,
        long calls,
        Long tokens,
        Double costUsd,
        Double costSharePercent
    ) {}

    public record AdminDashboardOverview(
        SystemMetrics metrics,
        AiUsageStats aiUsage,
        List<AdminRenderJobSummary> recentRenderJobs,
        Map<String, Long> projectsBySubject
    ) {}
}
