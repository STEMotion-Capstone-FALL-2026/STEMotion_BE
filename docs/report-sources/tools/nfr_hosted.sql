-- NFR-01 and NFR-02 from the production database (read-only, no personal data).
-- Run in Supabase > SQL Editor, then copy the single "result" cell back to Claude.
-- NFR-01: latency of real AI calls (ai_requests.latency_ms, written by AiRequestLogService for every provider call).
-- NFR-02: render jobs, QUEUED (created_at) to COMPLETED (updated_at of a COMPLETED job).
select json_build_object(
  'measured_at', now(),
  'nfr01', (
    select coalesce(json_agg(r order by r.request_type), '[]'::json) from (
      select request_type, count(*) as n,
             min(created_at)::date as first_day, max(created_at)::date as last_day,
             round(percentile_cont(0.50) within group (order by latency_ms)) as p50_ms,
             round(percentile_cont(0.95) within group (order by latency_ms)) as p95_ms,
             max(latency_ms) as max_ms,
             count(*) filter (where latency_ms > 15000) as over_15s
      from ai_requests
      where latency_ms is not null and coalesce(call_status, 'UNKNOWN') <> 'FAILED'
      group by request_type) r),
  'nfr01_last30_analysis', (
    select json_build_object('n', count(*),
             'p95_ms', round(percentile_cont(0.95) within group (order by latency_ms)),
             'max_ms', max(latency_ms))
    from (select latency_ms from ai_requests
          where request_type = 'ANALYSIS' and latency_ms is not null and coalesce(call_status, 'UNKNOWN') <> 'FAILED'
          order by created_at desc limit 30) a),
  'nfr02', (
    select coalesce(json_agg(j order by j.created_at), '[]'::json) from (
      select id::text as id, external_job_id, resolution, fps, created_at, updated_at,
             round(extract(epoch from (updated_at - created_at)))::int as queued_to_completed_s
      from render_jobs
      where status = 'COMPLETED' and created_at >= timestamp '2026-10-01'
      order by created_at desc limit 40) j)
) as result;
