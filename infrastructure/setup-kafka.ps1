$ErrorActionPreference = "Stop"

Write-Host "Creating job execution topic..."

docker exec job-kafka kafka-topics `
  --bootstrap-server localhost:9092 `
  --create `
  --if-not-exists `
  --topic job-execution-topic `
  --partitions 1 `
  --replication-factor 1

if ($LASTEXITCODE -ne 0) {
    throw "Kafka topic creation failed for job-execution-topic."
}

Write-Host "Creating job execution DLQ topic..."

docker exec job-kafka kafka-topics `
  --bootstrap-server localhost:9092 `
  --create `
  --if-not-exists `
  --topic job-execution-dlq `
  --partitions 1 `
  --replication-factor 1

if ($LASTEXITCODE -ne 0) {
    throw "Kafka topic creation failed for job-execution-dlq."
}

Write-Host "Listing Kafka topics..."

docker exec job-kafka kafka-topics `
  --bootstrap-server localhost:9092 `
  --list