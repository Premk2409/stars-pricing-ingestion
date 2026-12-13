package com.macys.pricing.ingestion.client;

import com.google.cloud.bigquery.*;
import com.macys.pricing.ingestion.model.RawPriceRecord;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class PriceBigQueryClient {

    private static final Logger log = LoggerFactory.getLogger(PriceBigQueryClient.class);

    private final BigQuery bigQueryClient;

    @Value("${pricing.ingestion.gcp-project-id:upm-common-proj}")
    private String projectId;

    @Value("${pricing.ingestion.bigquery-dataset:pricing_mart}")
    private String dataset;

    @Value("${pricing.ingestion.views.pricing:v_price_events_ledger}")
    private String pricingView;

    /**
     * Pulls pricing records from the PRICE team's BigQuery view.
     * Uses incremental watermark if provided, otherwise full snapshot query.
     */
    public List<RawPriceRecord> fetchPricingRecords(String watermark, int limit) {
        if (bigQueryClient == null) {
            log.info("Executing synthetic pull query (local/mock mode) with watermark: {}", watermark);
            return generateSyntheticRecords();
        }

        String sql = String.format(
                "SELECT tenant_code, priceable_item_type, business_id, parent_business_id, root_product_id, " +
                "       item_name, ticket_price, price_retail, sale_value, price_change_number, event_type, " +
                "       start_time, end_time, source_updated_at, disabled_flag " +
                "FROM `%s.%s.%s` ",
                projectId, dataset, pricingView);

        if (watermark != null && !watermark.isBlank()) {
            sql += String.format("WHERE source_updated_at > TIMESTAMP('%s') ", watermark);
        }

        sql += String.format("ORDER BY source_updated_at ASC LIMIT %d", limit);

        log.info("Executing BigQuery pull query: {}", sql);
        List<RawPriceRecord> records = new ArrayList<>();

        try {
            QueryJobConfiguration queryConfig = QueryJobConfiguration.newBuilder(sql).build();
            TableResult result = bigQueryClient.query(queryConfig);

            for (FieldValueList row : result.iterateAll()) {
                records.add(mapRow(row));
            }
            log.info("Successfully fetched {} records from BigQuery view {}.{}", records.size(), dataset, pricingView);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("BigQuery query execution was interrupted", e);
        } catch (Exception e) {
            log.error("Failed to query BigQuery view: {}", e.getMessage(), e);
            throw new RuntimeException("BigQuery query failed: " + e.getMessage(), e);
        }

        return records;
    }

    private RawPriceRecord mapRow(FieldValueList row) {
        return RawPriceRecord.builder()
                .tenantCode(row.get("tenant_code").getStringValue())
                .priceableItemType(row.get("priceable_item_type").getStringValue())
                .businessId(row.get("business_id").getLongValue())
                .parentBusinessId(row.get("parent_business_id").isNull() ? null : row.get("parent_business_id").getLongValue())
                .rootProductId(row.get("root_product_id").getLongValue())
                .itemName(row.get("item_name").isNull() ? null : row.get("item_name").getStringValue())
                .ticketPrice(row.get("ticket_price").isNull() ? BigDecimal.ZERO : new BigDecimal(row.get("ticket_price").getStringValue()))
                .priceRetail(row.get("price_retail").isNull() ? BigDecimal.ZERO : new BigDecimal(row.get("price_retail").getStringValue()))
                .saleValue(row.get("sale_value").isNull() ? null : new BigDecimal(row.get("sale_value").getStringValue()))
                .priceChangeNumber(row.get("price_change_number").isNull() ? null : row.get("price_change_number").getStringValue())
                .eventType(row.get("event_type").isNull() ? "PROMO" : row.get("event_type").getStringValue())
                .startTime(parseTimestamp(row.get("start_time")))
                .endTime(row.get("end_time").isNull() ? null : parseTimestamp(row.get("end_time")))
                .sourceUpdatedAt(parseTimestamp(row.get("source_updated_at")))
                .disabledFlag(row.get("disabled_flag").isNull() ? false : row.get("disabled_flag").getBooleanValue())
                .build();
    }

    private OffsetDateTime parseTimestamp(FieldValue field) {
        if (field.isNull()) return null;
        long epochMicro = field.getTimestampValue();
        return Instant.ofEpochMilli(epochMicro / 1000).atOffset(ZoneOffset.UTC);
    }

    private List<RawPriceRecord> generateSyntheticRecords() {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<RawPriceRecord> list = new ArrayList<>();

        // Synthetic Product
        list.add(RawPriceRecord.builder()
                .tenantCode("MCOM")
                .priceableItemType("PRODUCT")
                .businessId(10001L)
                .parentBusinessId(null)
                .rootProductId(10001L)
                .itemName("Club Room Men's Classic-Fit Polo Shirt")
                .ticketPrice(new BigDecimal("49.50"))
                .priceRetail(new BigDecimal("34.99"))
                .saleValue(new BigDecimal("14.51"))
                .priceChangeNumber("PCN-2026-FALL-01")
                .eventType("MARKDOWN")
                .startTime(now.minusDays(10))
                .endTime(now.plusDays(20))
                .sourceUpdatedAt(now)
                .disabledFlag(false)
                .build());

        // Synthetic Colorway
        list.add(RawPriceRecord.builder()
                .tenantCode("MCOM")
                .priceableItemType("COLORWAY")
                .businessId(1001L)
                .parentBusinessId(10001L)
                .rootProductId(10001L)
                .itemName("Black Polo")
                .ticketPrice(new BigDecimal("49.50"))
                .priceRetail(new BigDecimal("34.99"))
                .saleValue(new BigDecimal("14.51"))
                .priceChangeNumber("PCN-2026-FALL-01")
                .eventType("MARKDOWN")
                .startTime(now.minusDays(10))
                .endTime(now.plusDays(20))
                .sourceUpdatedAt(now)
                .disabledFlag(false)
                .build());

        // Synthetic UPC
        list.add(RawPriceRecord.builder()
                .tenantCode("MCOM")
                .priceableItemType("UPC")
                .businessId(100101L)
                .parentBusinessId(1001L)
                .rootProductId(10001L)
                .itemName("Black Polo - Size S")
                .ticketPrice(new BigDecimal("49.50"))
                .priceRetail(new BigDecimal("19.99"))
                .saleValue(new BigDecimal("29.51"))
                .priceChangeNumber("PCN-2026-CLR-02")
                .eventType("CLEARANCE")
                .startTime(now.minusDays(5))
                .endTime(null)
                .sourceUpdatedAt(now)
                .disabledFlag(false)
                .build());

        return list;
    }
}
