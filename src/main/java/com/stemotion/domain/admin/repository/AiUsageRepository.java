package com.stemotion.domain.admin.repository;

import com.stemotion.domain.ai.entity.AiRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;

public interface AiUsageRepository extends JpaRepository<AiRequest, String> {
    interface UsageRow {
        LocalDate getUsageDay(); String getModel(); String getUserId();
        Long getRequestCount(); Long getTokensIn(); Long getTokensOut();
        Long getUnknownTokenRequests(); Long getUnknownCostRequests(); Long getFailedRequests();
        BigDecimal getKnownCostUsd();
    }
    String FILTER = """
        FROM ai_requests a WHERE a.created_at >= :fromTime AND a.created_at < :untilTime
        AND (CAST(:model AS text) IS NULL OR a.model = CAST(:model AS text))
        AND (CAST(:userId AS text) IS NULL OR CAST(a.requester_id AS text) = CAST(:userId AS text))
        """;
    String GROUP = " GROUP BY 1, 2, 3 ";
    @Query(value = """
        SELECT CAST(a.created_at AT TIME ZONE :zone AS date) AS usageDay, a.model AS model,
        CAST(a.requester_id AS text) AS userId, count(*) AS requestCount,
        sum(CAST(a.input_tokens AS bigint)) AS tokensIn, sum(CAST(a.output_tokens AS bigint)) AS tokensOut,
        count(*) FILTER (WHERE a.input_tokens IS NULL OR a.output_tokens IS NULL) AS unknownTokenRequests,
        count(*) FILTER (WHERE a.monetary_cost IS NULL OR a.cost_currency IS DISTINCT FROM 'USD') AS unknownCostRequests,
        count(*) FILTER (WHERE a.call_status = 'FAILED') AS failedRequests,
        sum(a.monetary_cost) FILTER (WHERE a.cost_currency = 'USD') AS knownCostUsd
        """ + FILTER + GROUP + " ORDER BY usageDay DESC, a.model ASC, CAST(a.requester_id AS text) ASC NULLS LAST ",
        countQuery = "SELECT count(*) FROM (SELECT CAST(a.created_at AT TIME ZONE :zone AS date), a.model, a.requester_id " + FILTER + GROUP + ") grouped", nativeQuery = true)
    Page<UsageRow> aggregate(@Param("fromTime") Instant from, @Param("untilTime") Instant until,
        @Param("zone") String zone, @Param("model") String model, @Param("userId") String userId, Pageable page);

    /** Outcome counts for the report: how many calls succeeded, failed or never finished. */
    interface OutcomeTotals {
        Long getTotal(); Long getSucceeded(); Long getFailed(); Long getPending();
        Long getTokensIn(); Long getTokensOut(); BigDecimal getKnownCostUsd(); Long getSucceededWithoutPrice();
    }
    String RANGE = " FROM ai_requests a WHERE a.created_at >= :fromTime AND a.created_at < :untilTime ";
    @Query(value = """
        SELECT count(*) AS total,
        count(*) FILTER (WHERE a.call_status = 'SUCCEEDED') AS succeeded,
        count(*) FILTER (WHERE a.call_status = 'FAILED') AS failed,
        count(*) FILTER (WHERE a.call_status IN ('PENDING', 'UNKNOWN')) AS pending,
        sum(CAST(a.input_tokens AS bigint)) AS tokensIn, sum(CAST(a.output_tokens AS bigint)) AS tokensOut,
        sum(a.monetary_cost) FILTER (WHERE a.cost_currency = 'USD') AS knownCostUsd,
        count(*) FILTER (WHERE a.call_status = 'SUCCEEDED' AND (a.monetary_cost IS NULL OR a.cost_currency IS DISTINCT FROM 'USD')) AS succeededWithoutPrice
        """ + RANGE, nativeQuery = true)
    OutcomeTotals outcomes(@Param("fromTime") Instant from, @Param("untilTime") Instant until);

    /** Failed calls by the error code BE recorded and, when the AI service sent one, its own provider code. */
    interface FailureGroup { String getCode(); String getProviderCode(); Long getCalls(); String getLastAt(); }
    @Query(value = """
        SELECT COALESCE(a.response_data ->> 'error', 'UNKNOWN') AS code,
        NULLIF(a.response_data ->> 'providerCode', '') AS providerCode,
        count(*) AS calls, CAST(max(a.created_at) AS text) AS lastAt
        """ + RANGE + " AND a.call_status = 'FAILED' GROUP BY 1, 2 ORDER BY calls DESC, code ASC", nativeQuery = true)
    java.util.List<FailureGroup> failures(@Param("fromTime") Instant from, @Param("untilTime") Instant until);

    /** Successful calls per model, most expensive first; aliases match AiRequestRepository.ModelTotals. */
    @Query(value = """
        SELECT a.model AS model, count(*) AS calls,
        sum(CAST(COALESCE(a.cost_tokens, COALESCE(a.input_tokens, 0) + COALESCE(a.output_tokens, 0)) AS bigint)) AS tokens,
        sum(a.monetary_cost) FILTER (WHERE a.cost_currency = 'USD') AS cost
        """ + RANGE + " AND a.call_status = 'SUCCEEDED' GROUP BY a.model ORDER BY cost DESC NULLS LAST, calls DESC, model ASC", nativeQuery = true)
    java.util.List<com.stemotion.domain.ai.repository.AiRequestRepository.ModelTotals> modelTotals(
        @Param("fromTime") Instant from, @Param("untilTime") Instant until);
}
