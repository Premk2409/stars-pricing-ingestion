package com.macys.pricing.ingestion.service;

import com.macys.pricing.ingestion.model.RawPriceRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DataValidationServiceTest {

    private DataValidationService validationService;

    @BeforeEach
    void setUp() {
        validationService = new DataValidationService();
    }

    @Test
    @DisplayName("Should validate valid raw price record with no errors")
    void shouldPassValidRecord() {
        RawPriceRecord record = RawPriceRecord.builder()
                .tenantCode("MCOM")
                .priceableItemType("PRODUCT")
                .businessId(10001L)
                .rootProductId(10001L)
                .ticketPrice(new BigDecimal("49.50"))
                .priceRetail(new BigDecimal("34.99"))
                .startTime(OffsetDateTime.now())
                .endTime(OffsetDateTime.now().plusDays(10))
                .build();

        List<String> errors = validationService.validate(record);
        assertThat(errors).isEmpty();
    }

    @Test
    @DisplayName("Should reject record with invalid tenant and end date before start date")
    void shouldRejectInvalidTenantAndDateOrder() {
        RawPriceRecord record = RawPriceRecord.builder()
                .tenantCode("INVALID_TENANT")
                .priceableItemType("UNKNOWN_TYPE")
                .businessId(-5L)
                .rootProductId(0L)
                .ticketPrice(new BigDecimal("-10.00"))
                .startTime(OffsetDateTime.now())
                .endTime(OffsetDateTime.now().minusDays(5)) // invalid end before start
                .build();

        List<String> errors = validationService.validate(record);
        assertThat(errors).hasSizeGreaterThanOrEqualTo(5);
        assertThat(errors).anyMatch(e -> e.contains("Invalid tenantCode"));
        assertThat(errors).anyMatch(e -> e.contains("Invalid priceableItemType"));
        assertThat(errors).anyMatch(e -> e.contains("endTime cannot be earlier than startTime"));
    }
}
