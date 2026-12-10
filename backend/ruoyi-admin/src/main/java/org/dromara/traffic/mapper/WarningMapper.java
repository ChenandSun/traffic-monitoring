package org.dromara.traffic.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.dromara.traffic.model.TrafficData.Warning;

public interface WarningMapper extends BaseMapper<Warning> {
    @Insert("""
        INSERT INTO traffic_warning
          (id, source, source_event_id, location, occurred_at, original_plate, original_confidence,
           image, recognition_status, review_status, revision, created_at, task_id)
        VALUES
          (#{id}, #{source}, #{sourceEventId}, #{location}, #{occurredAt}, #{originalPlate}, #{originalConfidence},
           #{image}, #{recognitionStatus}, #{reviewStatus}, #{revision}, #{createdAt}, #{taskId})
        ON DUPLICATE KEY UPDATE id = id
        """)
    void insertOnce(Warning warning);
}
