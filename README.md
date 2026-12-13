# Stars Pricing Ingestion Service (`stars-pricing-ingestion`)

Pull-based data ingestion microservice connecting Google BigQuery to Cloud SQL (PostgreSQL).

## Architecture
- **Framework:** Spring Boot 3.4.3 / Java 21 LTS
- **Data Source:** Google Cloud BigQuery (`google-cloud-bigquery:2.45.0`)
- **Pipeline:** Cloud Scheduler $\rightarrow$ Cloud Run Ingestion $\rightarrow$ BigQuery Query $\rightarrow$ Validation & Transform $\rightarrow$ Idempotent PostgreSQL Upsert
- **Offline Mock Mode:** Automatically falls back to synthetic data when running locally without GCP credentials.

## Endpoints
```http
POST /api/v1/ingestion/run?type=INCREMENTAL
GET  /api/v1/ingestion/status
GET  /actuator/health
```

## Local Development
```bash
mvn clean test
mvn spring-boot:run
```
