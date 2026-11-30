package com.stemotion.domain.admin.service;

import com.stemotion.core.exception.ApiException;
import com.stemotion.domain.admin.repository.AiUsageRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.math.BigDecimal;
import java.util.List;

@Service
public class AiUsageService {
    private final AiUsageRepository repository;
    private final ZoneId zone;
    public AiUsageService(AiUsageRepository repository, @Value("${AI_USAGE_ZONE:Asia/Ho_Chi_Minh}") String zone) {
        this.repository = repository; this.zone = ZoneId.of(zone);
    }
    public record UsageGroup(LocalDate day, String model, String userId, long requestCount,
        Long tokensIn, Long tokensOut, long unknownTokenRequests, long failedRequests,
        BigDecimal estimatedCostUsd, BigDecimal knownEstimatedCostUsd, long unknownCostRequests) {}
    public record UsagePage(List<UsageGroup> content, int page, int size, long totalElements, int totalPages,
        LocalDate from, LocalDate to, String timezone) {}
    @Transactional(readOnly=true)
    public UsagePage find(LocalDate from, LocalDate to, String model, String userId, int page, int size) {
        LocalDate end = to == null ? LocalDate.now(zone) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (page < 0 || page > 100000 || size < 1 || size > 100 || start.isAfter(end)
                || ChronoUnit.DAYS.between(start, end) > 365 || (model != null && model.length() > 255)
                || (userId != null && userId.length() > 128)) throw ApiException.badRequest("Invalid usage filters/page; maximum date span is 366 days");
        var result = repository.aggregate(start.atStartOfDay(zone).toInstant(), end.plusDays(1).atStartOfDay(zone).toInstant(),
            zone.getId(), model, userId, PageRequest.of(page, size));
        var content = result.getContent().stream().map(r -> new UsageGroup(r.getUsageDay(), r.getModel(), r.getUserId(),
            r.getRequestCount(), r.getTokensIn(), r.getTokensOut(), r.getUnknownTokenRequests(), r.getFailedRequests(),
            r.getUnknownCostRequests() == 0 ? r.getKnownCostUsd() : null, r.getKnownCostUsd(), r.getUnknownCostRequests())).toList();
        return new UsagePage(content, page, size, result.getTotalElements(), result.getTotalPages(), start, end, zone.getId());
    }

    /** Whether a failed call reached the paid provider, which decides if it may have cost money. */
    public enum ProviderReached { NO, YES, MAYBE }
    public record FailureRow(String code, String providerCode, String label, ProviderReached providerReached,
        long calls, String lastAt) {}
    public record UsageSummary(LocalDate from, LocalDate to, String timezone,
        long totalRequests, long succeeded, long failed, long pending, Double successRatePercent,
        Long tokensIn, Long tokensOut, BigDecimal knownCostUsd, long succeededWithoutPrice,
        List<com.stemotion.domain.admin.dto.AdminDtos.AiModelUsage> models, List<FailureRow> failures) {}

    private record Meaning(String label, ProviderReached reached) {}
    /** Codes written by AiGateway / AiAlignmentClient / AiRequestLogService; labels are for the admin screen. */
    private static final java.util.Map<String, Meaning> MEANINGS = java.util.Map.ofEntries(
        java.util.Map.entry("AI_SERVICE_UNAVAILABLE", new Meaning("Không kết nối được AI service (máy chạy AI tắt hoặc mất mạng)", ProviderReached.NO)),
        java.util.Map.entry("AI_NOT_CONFIGURED", new Meaning("AI chưa được cấu hình (thiếu URL, khoá service hoặc key provider)", ProviderReached.NO)),
        java.util.Map.entry("AI_SERVICE_KEY_MISMATCH", new Meaning("Khoá giữa backend và AI service không khớp", ProviderReached.NO)),
        java.util.Map.entry("AI_INVALID_INPUT", new Meaning("Dữ liệu gửi cho AI không hợp lệ", ProviderReached.NO)),
        java.util.Map.entry("AI_BUSY", new Meaning("Provider quá tải hoặc hết hạn mức (429)", ProviderReached.NO)),
        java.util.Map.entry("AI_TIMEOUT", new Meaning("AI phản hồi quá lâu", ProviderReached.MAYBE)),
        java.util.Map.entry("AI_PROVIDER_FAILED", new Meaning("Provider (OpenAI) báo lỗi hoặc kết quả không đọc được", ProviderReached.MAYBE)),
        java.util.Map.entry("AI_INVALID_OUTPUT", new Meaning("AI trả kết quả thiếu hoặc sai, bị từ chối", ProviderReached.YES)),
        java.util.Map.entry("AI_INVALID_RESPONSE", new Meaning("AI service trả response sai định dạng", ProviderReached.MAYBE)),
        java.util.Map.entry("AI_CALL_FAILED", new Meaning("Lỗi khi gọi AI (không rõ nguyên nhân)", ProviderReached.MAYBE)),
        java.util.Map.entry("AI_ALIGNMENT_FAILED", new Meaning("Căn chỉnh phụ đề (Whisper) thất bại", ProviderReached.MAYBE)));
    private static final Meaning UNKNOWN_MEANING = new Meaning("Lỗi khác", ProviderReached.MAYBE);

    static FailureRow failureRow(String code, String providerCode, Long calls, String lastAt) {
        Meaning meaning = MEANINGS.getOrDefault(code, UNKNOWN_MEANING);
        return new FailureRow(code, providerCode, meaning.label(), meaning.reached(), calls == null ? 0 : calls, lastAt);
    }

    /**
     * Success/failure report for a date range (default: the last 30 days), so an admin sees not only
     * what AI cost but how often it failed and why. Failed calls carry no tokens: BE never received them.
     */
    @Transactional(readOnly=true)
    public UsageSummary summary(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? LocalDate.now(zone) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) > 365)
            throw ApiException.badRequest("Invalid usage range; maximum date span is 366 days");
        var fromTime = start.atStartOfDay(zone).toInstant();
        var untilTime = end.plusDays(1).atStartOfDay(zone).toInstant();
        var totals = repository.outcomes(fromTime, untilTime);
        long succeeded = value(totals == null ? null : totals.getSucceeded());
        long failed = value(totals == null ? null : totals.getFailed());
        Double rate = succeeded + failed == 0 ? null
            : Math.round(succeeded * 1000.0 / (succeeded + failed)) / 10.0;
        var failures = repository.failures(fromTime, untilTime).stream()
            .map(f -> failureRow(f.getCode(), f.getProviderCode(), f.getCalls(), f.getLastAt())).toList();
        return new UsageSummary(start, end, zone.getId(),
            value(totals == null ? null : totals.getTotal()), succeeded, failed,
            value(totals == null ? null : totals.getPending()), rate,
            totals == null ? null : totals.getTokensIn(), totals == null ? null : totals.getTokensOut(),
            totals == null ? null : totals.getKnownCostUsd(),
            value(totals == null ? null : totals.getSucceededWithoutPrice()),
            AdminMetricsService.modelMix(repository.modelTotals(fromTime, untilTime)), failures);
    }

    private static long value(Long number) { return number == null ? 0L : number; }
}
