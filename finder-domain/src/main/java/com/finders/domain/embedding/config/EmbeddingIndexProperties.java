package com.finders.domain.embedding.config;

import lombok.Getter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Getter
@Component
@ConfigurationProperties("finders.features")
public class EmbeddingIndexProperties {
    private boolean enabled = false;
    public void setEnabled(boolean value) { enabled = value; }
    private int batchSize = 5;
    private int maxAttempts = 3;
    private int maxRefreshAttempts = 5;
    private long leaseSeconds = 900;
    private long retryDelaySeconds = 60;
    private long maxImageBytes = 10 * 1024 * 1024;

    public void setBatchSize(int value) { batchSize = (int) bounded(value, 1, 100, "batch-size"); }
    public void setMaxAttempts(int value) { maxAttempts = (int) bounded(value, 1, 10, "max-attempts"); }
    public void setMaxRefreshAttempts(int value) { maxRefreshAttempts = (int) bounded(value, 1, 20, "max-refresh-attempts"); }
    public void setLeaseSeconds(long value) { leaseSeconds = bounded(value, 30, 3600, "lease-seconds"); }
    public void setRetryDelaySeconds(long value) { retryDelaySeconds = bounded(value, 1, 86400, "retry-delay-seconds"); }
    public void setMaxImageBytes(long value) { maxImageBytes = bounded(value, 1, 10 * 1024 * 1024, "max-image-bytes"); }

    private long bounded(long value, long min, long max, String setting) {
        if (value < min || value > max) throw new IllegalArgumentException(setting + " must be between " + min + " and " + max);
        return value;
    }
}
