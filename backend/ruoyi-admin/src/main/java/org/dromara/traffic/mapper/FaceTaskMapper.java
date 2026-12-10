package org.dromara.traffic.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.dromara.traffic.model.TrafficData.FaceTask;

public interface FaceTaskMapper extends BaseMapper<FaceTask> {
    @Insert("""
        INSERT INTO traffic_face_task
          (id, origin, external_id, warning_id, original_plate, image, status, created_at, updated_at)
        VALUES
          (#{id}, #{origin}, #{externalId}, #{warningId}, #{originalPlate}, #{image}, #{status}, #{createdAt}, #{updatedAt})
        ON DUPLICATE KEY UPDATE id = id
        """)
    void insertOnce(FaceTask task);
}
