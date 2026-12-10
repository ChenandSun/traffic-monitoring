package org.dromara.traffic;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;
import java.nio.file.Path;

@ConfigurationProperties("traffic")
public record TrafficProperties(
    String system, Path evidenceDirectory, BigDecimal confidenceThreshold,
    String detectionKey, String taskKey, String resultKey, String imageKey,
    String faceUrl, String bypassUrl, String algorithmUrl, String algorithmKey,
    String primaryUrl, String primaryKey
) {
    public boolean bypass() {
        return "bypass".equals(system);
    }

    public boolean face() {
        return "face".equals(system);
    }
}
