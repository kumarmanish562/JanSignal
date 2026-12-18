package com.nobitech.jansignal.config.dynamodb;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.util.Set;

@ConfigurationProperties(prefix = "jansignal.dynamodb")
public class DynamoDbProperties {

    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1", "::1", "[::1]");

    public enum ConnectionMode {
        LOCAL,
        CLOUD
    }

    private boolean enabled = false;
    private ConnectionMode mode = ConnectionMode.LOCAL;
    private String region;
    private String tableName;
    private URI endpoint;

    @PostConstruct
    public void validate() {
        if (!enabled) {
            return;
        }
        if (region == null || region.isBlank()) {
            throw new IllegalStateException("jansignal.dynamodb.region must be configured when DynamoDB is enabled.");
        }
        if (tableName == null || tableName.isBlank()) {
            throw new IllegalStateException(
                    "jansignal.dynamodb.table-name must be configured when DynamoDB is enabled.");
        }
        if (mode == ConnectionMode.LOCAL) {
            if (endpoint == null || endpoint.getHost() == null) {
                throw new IllegalStateException(
                        "jansignal.dynamodb.endpoint must be set to a loopback URI in LOCAL mode.");
            }
            if (!LOOPBACK_HOSTS.contains(endpoint.getHost().toLowerCase())) {
                throw new IllegalStateException(
                        "jansignal.dynamodb.endpoint must be a loopback address in LOCAL mode, got: "
                                + endpoint.getHost());
            }
        } else if (endpoint != null) {
            throw new IllegalStateException(
                    "jansignal.dynamodb.endpoint must not be set in CLOUD mode.");
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public ConnectionMode getMode() {
        return mode;
    }

    public void setMode(ConnectionMode mode) {
        this.mode = mode;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getTableName() {
        return tableName;
    }

    public void setTableName(String tableName) {
        this.tableName = tableName;
    }

    public URI getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(URI endpoint) {
        this.endpoint = endpoint;
    }
}
