package com.macys.pricing.ingestion.service;

import com.macys.pricing.ingestion.client.PriceBigQueryClient;
import com.macys.pricing.ingestion.model.IngestionResult;
import com.macys.pricing.ingestion.model.RawPriceRecord;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@RequiredArgsConstructor
public class IngestionOrchestratorService {

    private static final Logger log = LoggerFactory.getLogger(IngestionOrchestratorService.class);

    private final PriceBigQueryClient bigQueryClient;
    private final DataValidationService validationService;
    private final DataTransformationService transformationService;
    private final JdbcTemplate jdbcTemplate;

    public IngestionResult executePullIngestion(String runType, int batchLimit) {
        String runId = "RUN-" + OffsetDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        OffsetDateTime startTime = OffsetDateTime.now();

        log.info("Starting {} ingestion run: {}", runType, runId);

        // 1. Record START status
        jdbcTemplate.update(
                "INSERT INTO ingestion_runs (run_id, run_type, status, start_time) VALUES (?, ?, 'STARTED', ?)",
                runId, runType, Timestamp.from(startTime.toInstant()));

        // 2. Fetch last watermark if INCREMENTAL
        String lastWatermark = null;
        if ("INCREMENTAL".equalsIgnoreCase(runType)) {
            List<String> watermarks = jdbcTemplate.queryForList(
                    "SELECT last_watermark FROM ingestion_watermarks WHERE dataset_name = 'PRICE_VIEWS_MASTER'",
                    String.class);
            if (!watermarks.isEmpty()) {
                lastWatermark = watermarks.get(0);
            }
        }

        long extracted = 0;
        long inserted = 0;
        long rejected = 0;
        String latestWatermark = lastWatermark;
        String errorSummary = null;

        try {
            // 3. Pull records from BigQuery view
            List<RawPriceRecord> records = bigQueryClient.fetchPricingRecords(lastWatermark, batchLimit);
            extracted = records.size();

            // 4. Validate & Upsert each record
            for (RawPriceRecord record : records) {
                List<String> errors = validationService.validate(record);
                if (!errors.isEmpty()) {
                    rejected++;
                    log.warn("Record rejected: {} Errors: {}", record.getBusinessId(), errors);
                    jdbcTemplate.update(
                            "INSERT INTO ingestion_errors (run_id, record_identifier, error_reason) VALUES (?, ?, ?)",
                            runId, record.getPriceableItemType() + "-" + record.getBusinessId(), String.join("; ", errors));
                } else {
                    transformationService.upsertRecord(record);
                    inserted++;

                    if (record.getSourceUpdatedAt() != null) {
                        String recordTs = record.getSourceUpdatedAt().toString();
                        if (latestWatermark == null || recordTs.compareTo(latestWatermark) > 0) {
                            latestWatermark = recordTs;
                        }
                    }
                }
            }

            // 5. Commit Watermark if new changes were processed
            if (latestWatermark != null && !"FULL".equalsIgnoreCase(runType)) {
                jdbcTemplate.update(
                        "INSERT INTO ingestion_watermarks (dataset_name, last_watermark, updated_at) " +
                        "VALUES ('PRICE_VIEWS_MASTER', ?, NOW()) " +
                        "ON CONFLICT (dataset_name) DO UPDATE SET last_watermark = EXCLUDED.last_watermark, updated_at = NOW()",
                        latestWatermark);
            }

            OffsetDateTime endTime = OffsetDateTime.now();
            jdbcTemplate.update(
                    "UPDATE ingestion_runs SET status = 'SUCCEEDED', end_time = ?, rows_extracted = ?, rows_inserted = ?, rows_rejected = ? " +
                    "WHERE run_id = ?",
                    Timestamp.from(endTime.toInstant()), extracted, inserted, rejected, runId);

            log.info("Ingestion run {} SUCCEEDED: {} extracted, {} upserted, {} rejected", runId, extracted, inserted, rejected);

            return IngestionResult.builder()
                    .runId(runId)
                    .runType(runType)
                    .status("SUCCEEDED")
                    .startTime(startTime)
                    .endTime(endTime)
                    .sourceWatermark(latestWatermark)
                    .rowsExtracted(extracted)
                    .rowsInserted(inserted)
                    .rowsRejected(rejected)
                    .build();

        } catch (Exception e) {
            log.error("Ingestion run {} FAILED: {}", runId, e.getMessage(), e);
            errorSummary = e.getMessage();
            jdbcTemplate.update(
                    "UPDATE ingestion_runs SET status = 'FAILED', end_time = NOW(), error_summary = ? WHERE run_id = ?",
                    errorSummary, runId);

            return IngestionResult.builder()
                    .runId(runId)
                    .runType(runType)
                    .status("FAILED")
                    .startTime(startTime)
                    .endTime(OffsetDateTime.now())
                    .errorSummary(errorSummary)
                    .build();
        }
    }
}
