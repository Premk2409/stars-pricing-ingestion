package com.macys.pricing.ingestion.service;

import com.macys.pricing.ingestion.model.RawPriceRecord;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.util.List;

@Service
@RequiredArgsConstructor
public class DataTransformationService {

    private static final Logger log = LoggerFactory.getLogger(DataTransformationService.class);

    private final JdbcTemplate jdbcTemplate;

    /**
     * Idempotently upserts a validated RawPriceRecord into the 4 serving tables:
     * priceable_items -> item_base_prices -> price_events -> price_schedules
     */
    @Transactional
    public void upsertRecord(RawPriceRecord r) {
        // 1. Resolve Parent priceable_item_id if parentBusinessId is present
        Long parentPriceableItemId = null;
        if (r.getParentBusinessId() != null) {
            String parentType = r.getPriceableItemType().equals("UPC") ? "COLORWAY" : "PRODUCT";
            List<Long> parentIds = jdbcTemplate.queryForList(
                    "SELECT priceable_item_id FROM priceable_items " +
                    "WHERE tenant_code = ? AND priceable_item_type = ? AND business_id = ?",
                    Long.class, r.getTenantCode(), parentType, r.getParentBusinessId());
            if (!parentIds.isEmpty()) {
                parentPriceableItemId = parentIds.get(0);
            }
        }

        // 2. Upsert into priceable_items
        String upsertItemSql = 
                "INSERT INTO priceable_items (tenant_code, priceable_item_type, business_id, parent_priceable_item_id, root_product_id, item_name, updated_at) " +
                "VALUES (?, ?, ?, ?, ?, ?, NOW()) " +
                "ON CONFLICT (tenant_code, priceable_item_type, business_id) " +
                "DO UPDATE SET parent_priceable_item_id = EXCLUDED.parent_priceable_item_id, " +
                "              item_name = COALESCE(EXCLUDED.item_name, priceable_items.item_name), " +
                "              updated_at = NOW() " +
                "RETURNING priceable_item_id";

        Long priceableItemId = jdbcTemplate.queryForObject(
                upsertItemSql, Long.class,
                r.getTenantCode(), r.getPriceableItemType(), r.getBusinessId(),
                parentPriceableItemId, r.getRootProductId(), r.getItemName());

        // 3. Upsert into item_base_prices
        if (r.getTicketPrice() != null) {
            String upsertBaseSql = 
                    "INSERT INTO item_base_prices (priceable_item_id, ticket_price, suggested_retail_price, currency, updated_at) " +
                    "VALUES (?, ?, ?, 'USD', NOW()) " +
                    "ON CONFLICT (priceable_item_id) " +
                    "DO UPDATE SET ticket_price = EXCLUDED.ticket_price, " +
                    "              suggested_retail_price = EXCLUDED.suggested_retail_price, " +
                    "              updated_at = NOW()";

            jdbcTemplate.update(upsertBaseSql, priceableItemId, r.getTicketPrice(), r.getTicketPrice());
        }

        // 4. Upsert into price_events & price_schedules if promotional schedule exists
        if (r.getPriceChangeNumber() != null && r.getPriceRetail() != null) {
            String upsertEventSql = 
                    "INSERT INTO price_events (tenant_code, price_change_number, event_type, start_time, end_time, sale_value, updated_at) " +
                    "VALUES (?, ?, ?, ?, ?, ?, NOW()) " +
                    "ON CONFLICT (price_change_number) " +
                    "DO UPDATE SET start_time = EXCLUDED.start_time, " +
                    "              end_time = EXCLUDED.end_time, " +
                    "              sale_value = EXCLUDED.sale_value, " +
                    "              updated_at = NOW() " +
                    "RETURNING price_event_id";

            Timestamp startTs = Timestamp.from(r.getStartTime().toInstant());
            Timestamp endTs = r.getEndTime() != null ? Timestamp.from(r.getEndTime().toInstant()) : null;

            Long priceEventId = jdbcTemplate.queryForObject(
                    upsertEventSql, Long.class,
                    r.getTenantCode(), r.getPriceChangeNumber(), r.getEventType(),
                    startTs, endTs, r.getSaleValue());

            String upsertScheduleSql = 
                    "INSERT INTO price_schedules (price_event_id, priceable_item_id, start_time, end_time, price_original, price_retail, sale_value, disabled_flag, updated_at) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW()) " +
                    "ON CONFLICT (price_event_id, priceable_item_id) " +
                    "DO UPDATE SET start_time = EXCLUDED.start_time, " +
                    "              end_time = EXCLUDED.end_time, " +
                    "              price_retail = EXCLUDED.price_retail, " +
                    "              disabled_flag = EXCLUDED.disabled_flag, " +
                    "              updated_at = NOW()";

            jdbcTemplate.update(
                    upsertScheduleSql,
                    priceEventId, priceableItemId, startTs, endTs,
                    r.getTicketPrice(), r.getPriceRetail(), r.getSaleValue(),
                    r.getDisabledFlag() != null ? r.getDisabledFlag() : false);
        }
    }
}
