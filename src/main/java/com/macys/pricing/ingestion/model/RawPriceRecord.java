package com.macys.pricing.ingestion.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RawPriceRecord {
    private String tenantCode;
    private String priceableItemType; // PRODUCT, COLORWAY, UPC
    private Long businessId;
    private Long parentBusinessId;
    private Long rootProductId;
    private String itemName;

    private BigDecimal ticketPrice;
    private BigDecimal priceRetail;
    private BigDecimal saleValue;

    private String priceChangeNumber;
    private String eventType;
    private OffsetDateTime startTime;
    private OffsetDateTime endTime;

    private OffsetDateTime sourceUpdatedAt;
    private Boolean disabledFlag;
}
