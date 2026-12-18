package com.nobitech.jansignal.reconciliation.application;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.UUID;

@Component
@Validated
@ConfigurationProperties(prefix = "jansignal.reconciliation.worker")
public class ReconciliationWorkerProperties {

    private boolean enabled = false;
    private String workerId = "worker-" + UUID.randomUUID().toString().substring(0, 8);
    @Min(500)
    private long pollingIntervalMs = 10000;
    @Min(1) @Max(50)
    private int batchSize = 10;
    @Min(1) @Max(8)
    private int maxConcurrency = 2;
    @Min(1) @Max(20)
    private int maxAttempts = 5;
    @Min(5) @Max(600)
    private long leaseDurationSeconds = 60;
    @Min(1)
    private long initialRetryDelaySeconds = 5;
    @Min(5)
    private long maxRetryDelaySeconds = 300;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getWorkerId() { return workerId; }
    public void setWorkerId(String workerId) { this.workerId = workerId; }
    public long getPollingIntervalMs() { return pollingIntervalMs; }
    public void setPollingIntervalMs(long pollingIntervalMs) { this.pollingIntervalMs = pollingIntervalMs; }
    public int getBatchSize() { return batchSize; }
    public void setBatchSize(int batchSize) { this.batchSize = batchSize; }
    public int getMaxConcurrency() { return maxConcurrency; }
    public void setMaxConcurrency(int maxConcurrency) { this.maxConcurrency = maxConcurrency; }
    public int getMaxAttempts() { return maxAttempts; }
    public void setMaxAttempts(int maxAttempts) { this.maxAttempts = maxAttempts; }
    public long getLeaseDurationSeconds() { return leaseDurationSeconds; }
    public void setLeaseDurationSeconds(long leaseDurationSeconds) { this.leaseDurationSeconds = leaseDurationSeconds; }
    public long getInitialRetryDelaySeconds() { return initialRetryDelaySeconds; }
    public void setInitialRetryDelaySeconds(long initialRetryDelaySeconds) { this.initialRetryDelaySeconds = initialRetryDelaySeconds; }
    public long getMaxRetryDelaySeconds() { return maxRetryDelaySeconds; }
    public void setMaxRetryDelaySeconds(long maxRetryDelaySeconds) { this.maxRetryDelaySeconds = maxRetryDelaySeconds; }
}
