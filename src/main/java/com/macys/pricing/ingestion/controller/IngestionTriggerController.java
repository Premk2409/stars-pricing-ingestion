package com.macys.pricing.ingestion.controller;

import com.macys.pricing.ingestion.model.IngestionResult;
import com.macys.pricing.ingestion.service.IngestionOrchestratorService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ingestion")
@RequiredArgsConstructor
public class IngestionTriggerController {

    private final IngestionOrchestratorService orchestratorService;
    private final JdbcTemplate jdbcTemplate;

    @PostMapping("/run")
    public ResponseEntity<IngestionResult> triggerIngestion(
            @RequestParam(defaultValue = "INCREMENTAL") String type,
            @RequestParam(defaultValue = "500") int limit) {

        IngestionResult result = orchestratorService.executePullIngestion(type, limit);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStatus() {
        Map<String, Object> response = new LinkedHashMap<>();

        List<Map<String, Object>> recentRuns = jdbcTemplate.queryForList(
                "SELECT run_id, run_type, status, start_time, end_time, rows_extracted, rows_inserted, rows_rejected, error_summary " +
                "FROM ingestion_runs ORDER BY start_time DESC LIMIT 5");

        List<Map<String, Object>> watermarks = jdbcTemplate.queryForList(
                "SELECT dataset_name, last_watermark, updated_at FROM ingestion_watermarks");

        response.put("service", "stars-pricing-ingestion");
        response.put("watermarks", watermarks);
        response.put("recentRuns", recentRuns);

        return ResponseEntity.ok(response);
    }
}
