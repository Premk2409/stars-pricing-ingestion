package com.macys.pricing.ingestion.service;

import com.macys.pricing.ingestion.model.RawPriceRecord;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Service
public class DataValidationService {

    public List<String> validate(RawPriceRecord record) {
        List<String> errors = new ArrayList<>();

        if (record.getTenantCode() == null || (!record.getTenantCode().equals("MCOM") && !record.getTenantCode().equals("BCOM"))) {
            errors.add("Invalid tenantCode: " + record.getTenantCode() + " (Must be MCOM or BCOM)");
        }

        if (record.getPriceableItemType() == null || 
            (!record.getPriceableItemType().equals("PRODUCT") && 
             !record.getPriceableItemType().equals("COLORWAY") && 
             !record.getPriceableItemType().equals("UPC"))) {
            errors.add("Invalid priceableItemType: " + record.getPriceableItemType());
        }

        if (record.getBusinessId() == null || record.getBusinessId() <= 0) {
            errors.add("Invalid businessId: " + record.getBusinessId());
        }

        if (record.getRootProductId() == null || record.getRootProductId() <= 0) {
            errors.add("Invalid rootProductId: " + record.getRootProductId());
        }

        if (record.getTicketPrice() == null || record.getTicketPrice().compareTo(BigDecimal.ZERO) < 0) {
            errors.add("Invalid ticketPrice: " + record.getTicketPrice());
        }

        if (record.getPriceRetail() != null && record.getPriceRetail().compareTo(BigDecimal.ZERO) < 0) {
            errors.add("Invalid priceRetail: " + record.getPriceRetail());
        }

        if (record.getStartTime() == null) {
            errors.add("startTime cannot be null");
        }

        if (record.getStartTime() != null && record.getEndTime() != null && record.getEndTime().isBefore(record.getStartTime())) {
            errors.add("endTime cannot be earlier than startTime");
        }

        return errors;
    }
}
