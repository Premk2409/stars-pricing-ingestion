package com.macys.pricing.ingestion.config;

import com.google.cloud.bigquery.BigQuery;
import com.google.cloud.bigquery.BigQueryOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BigQueryConfig {

    private static final Logger log = LoggerFactory.getLogger(BigQueryConfig.class);

    @Value("${pricing.ingestion.gcp-project-id:upm-common-proj}")
    private String gcpProjectId;

    @Value("${pricing.ingestion.mock-mode:true}")
    private boolean mockMode;

    @Bean
    public BigQuery bigQueryClient() {
        if (mockMode) {
            log.info("BigQuery mock mode is enabled. Running without live GCP BigQuery credentials.");
            return null;
        }

        try {
            log.info("Initializing Google Cloud BigQuery client for project: {}", gcpProjectId);
            return BigQueryOptions.newBuilder()
                    .setProjectId(gcpProjectId)
                    .build()
                    .getService();
        } catch (Exception e) {
            log.warn("Could not authenticate with GCP BigQuery: {}. Falling back to mock client.", e.getMessage());
            return null;
        }
    }
}
