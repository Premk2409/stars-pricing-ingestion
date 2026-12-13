package com.macys.pricing.ingestion.client;

import com.google.cloud.bigquery.*;
import com.macys.pricing.ingestion.model.RawPriceRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

@Component
public class PriceBigQueryClient {

    private static final Logger log = LoggerFactory.getLogger(PriceBigQueryClient.class);

    private final BigQuery bigQueryClient;

    public PriceBigQueryClient(@Autowired(required = false) BigQuery bigQueryClient) {
        this.bigQueryClient = bigQueryClient;
    }

    // Source Data Project (Where the tables live)
    @Value("${pricing.ingestion.gcp-project-id:upm-common-proj}")
    private String sourceProjectId;

    @Value("${pricing.ingestion.bigquery-dataset:upm_pricing_ds}")
    private String dataset;

    @Value("${pricing.ingestion.views.pricing:sku_pricing_daily_snapshot}")
    private String pricingView;

    /**
     * Pulls pricing records from the BigQuery snapshot table or view.
     */
    public List<RawPriceRecord> fetchPricingRecords(String watermark, int limit) {
        if (bigQueryClient == null) {
            log.info("Executing synthetic pull query (local/mock mode) with watermark: {}", watermark);
            return generateSyntheticRecords();
        }

        boolean isSnapshotTable = pricingView.toLowerCase().contains("snapshot");
        String sql;

        if (isSnapshotTable) {
            // Query PIM Pricing BQ Pilot Table: upm-common-proj.upm_pricing_ds.sku_pricing_daily_snapshot
            sql = String.format(
                    "SELECT loc_nbr, sku_upc_nbr, price_type, event_id, event_name, first_ticket_price, " +
                    "       best_price, prior_price, display_code, start_ts, end_ts, sale_value " +
                    "FROM `%s.%s.%s` " +
                    "WHERE gbq_partition_date = CURRENT_DATE() " +
                    "LIMIT %d",
                    sourceProjectId, dataset, pricingView, limit);
        } else {
            // Standard multi-tier pricing view
            sql = String.format(
                    "SELECT tenant_code, priceable_item_type, business_id, parent_business_id, root_product_id, " +
                    "       item_name, ticket_price, price_retail, sale_value, price_change_number, event_type, " +
                    "       start_time, end_time, source_updated_at, disabled_flag " +
                    "FROM `%s.%s.%s` ",
                    sourceProjectId, dataset, pricingView);

            if (watermark != null && !watermark.isBlank()) {
                sql += String.format("WHERE source_updated_at > TIMESTAMP('%s') ", watermark);
            }
            sql += String.format("ORDER BY source_updated_at ASC LIMIT %d", limit);
        }

        log.info("Executing cross-project BigQuery pull query: {}", sql);
        List<RawPriceRecord> records = new ArrayList<>();

        try {
            QueryJobConfiguration queryConfig = QueryJobConfiguration.newBuilder(sql).build();
            TableResult result = bigQueryClient.query(queryConfig);

            for (FieldValueList row : result.iterateAll()) {
                if (isSnapshotTable) {
                    records.add(mapSnapshotRow(row));
                } else {
                    records.add(mapRow(row));
                }
            }
            log.info("Successfully fetched {} records from BigQuery table {}.{}", records.size(), dataset, pricingView);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("BigQuery query execution was interrupted", e);
        } catch (Exception e) {
            log.error("Failed to query BigQuery view: {}", e.getMessage(), e);
            throw new RuntimeException("BigQuery query failed: " + e.getMessage(), e);
        }

        return records;
    }

    private RawPriceRecord mapSnapshotRow(FieldValueList row) {
        long locNbr = row.get("loc_nbr").getLongValue();
        String tenant = (locNbr == 959) ? "BCOM" : "MCOM";
        String upcStr = row.get("sku_upc_nbr").getStringValue();
        long businessId = Long.parseLong(upcStr.replaceAll("[^0-9]", ""));

        BigDecimal ticketPrice = row.get("first_ticket_price").isNull() ? BigDecimal.ZERO : new BigDecimal(row.get("first_ticket_price").getStringValue());
        BigDecimal bestPrice = row.get("best_price").isNull() ? ticketPrice : new BigDecimal(row.get("best_price").getStringValue());
        BigDecimal saleVal = row.get("sale_value").isNull() ? ticketPrice.subtract(bestPrice) : new BigDecimal(row.get("sale_value").getStringValue());

        String eventId = row.get("event_id").isNull() ? "PCN-REGULAR" : row.get("event_id").getStringValue();
        String eventName = row.get("event_name").isNull() ? "Active Retail Price" : row.get("event_name").getStringValue();
        String priceType = row.get("price_type").isNull() ? "PROMO" : row.get("price_type").getStringValue();

        OffsetDateTime startTs = parseTimestamp(row.get("start_ts"));
        OffsetDateTime endTs = row.get("end_ts").isNull() ? null : parseTimestamp(row.get("end_ts"));

        return RawPriceRecord.builder()
                .tenantCode(tenant)
                .priceableItemType("UPC")
                .businessId(businessId)
                .parentBusinessId(null)
                .rootProductId(560825L) // Pilot Master Style ID (Levi's 501 Jeans)
                .itemName(eventName)
                .ticketPrice(ticketPrice)
                .priceRetail(bestPrice)
                .saleValue(saleVal)
                .priceChangeNumber(eventId)
                .eventType(priceType)
                .startTime(startTs != null ? startTs : OffsetDateTime.now(ZoneOffset.UTC))
                .endTime(endTs)
                .sourceUpdatedAt(startTs != null ? startTs : OffsetDateTime.now(ZoneOffset.UTC))
                .disabledFlag(false)
                .build();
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

        return list;
    }
}
