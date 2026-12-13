package com.macys.pricing.ingestion.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class IngestionResult {
    private String runId;
    private String runType; // FULL or INCREMENTAL
    private String status;  // SUCCEEDED, FAILED, PARTIAL
    private OffsetDateTime startTime;
    private OffsetDateTime endTime;
    private String sourceWatermark;
    private long rowsExtracted;
    private long rowsInserted;
    private long rowsUpdated;
    private long rowsUnchanged;
    private long rowsRejected;
    private String errorSummary;
}
