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

    // Compute / Job Project (Where query execution jobs run and are billed)
    @Value("${pricing.ingestion.job-project-id:stella-upm-proj}")
    private String jobProjectId;

    @Value("${pricing.ingestion.mock-mode:false}")
    private boolean mockMode;

    @Bean
    public BigQuery bigQueryClient() {
        if (mockMode) {
            log.info("BigQuery mock mode is enabled. Running without live GCP BigQuery credentials.");
            return null;
        }

        try {
            log.info("Initializing Google Cloud BigQuery client with compute job project: {}", jobProjectId);
            return BigQueryOptions.newBuilder()
                    .setProjectId(jobProjectId)
                    .build()
                    .getService();
        } catch (Exception e) {
            log.warn("Could not authenticate with GCP BigQuery: {}. Falling back to mock client.", e.getMessage());
            return null;
        }
    }
}
