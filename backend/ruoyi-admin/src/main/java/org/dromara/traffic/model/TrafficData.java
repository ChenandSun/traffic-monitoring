package org.dromara.traffic.model;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class TrafficData {
    private TrafficData() {
    }

    @Data
    @TableName("traffic_warning")
    public static class Warning {
        @TableId(type = IdType.INPUT)
        private String id;
        private String source;
        private String sourceEventId;
        private String location;
        private LocalDateTime occurredAt;
        private String originalPlate;
        private BigDecimal originalConfidence;
        private String image;
        private String recognitionStatus;
        private String recognizedPlate;
        private BigDecimal recognizedConfidence;
        private String recognitionError;
        private String taskId;
        private String reviewStatus;
        private String verifiedPlate;
        private String reviewReason;
        private String reviewedBy;
        private LocalDateTime reviewedAt;
        private Long revision;
        private LocalDateTime createdAt;
    }

    @Data
    @TableName("traffic_face_task")
    public static class FaceTask {
        @TableId(type = IdType.INPUT)
        private String id;
        private String origin;
        private String externalId;
        private String warningId;
        private String originalPlate;
        private String image;
        private String status;
        private String plate;
        private BigDecimal confidence;
        private String error;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    @Data
    @TableName("traffic_job")
    public static class Job {
        @TableId(type = IdType.INPUT)
        private String id;
        private String kind;
        private String referenceId;
        private String payload;
        private String status;
        private Integer attempts;
        private LocalDateTime nextRun;
        private LocalDateTime leaseUntil;
        private String lastError;
    }
}
