package org.dromara.traffic;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.dromara.traffic.model.TrafficApi.*;
import org.dromara.traffic.model.TrafficData.FaceTask;
import org.dromara.traffic.model.TrafficData.Warning;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;

@org.springframework.context.annotation.Profile("traffic")
@RestController
@RequestMapping("/traffic/integration")
@RequiredArgsConstructor
public class TrafficIntegrationController {
    private final TrafficProperties properties;
    private final TrafficService service;
    private final EvidenceStore evidence;

    @PostMapping(value = "/detections", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Warning detection(@RequestHeader(value = "X-Service-Key", required = false) String key,
                             @Valid @RequestPart("event") Detection event, @RequestPart("image") MultipartFile image)
        throws IOException {
        require(properties.bypass(), properties.detectionKey(), key);
        return service.detect(event, evidence.save(image.getBytes()));
    }

    @PostMapping(value = "/tasks", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    public FaceTask standalone(@RequestHeader(value = "X-Service-Key", required = false) String key,
                               @Valid @RequestPart("task") ExternalTask task, @RequestPart("image") MultipartFile image)
        throws IOException {
        require(properties.face(), properties.taskKey(), key);
        return service.submit("EXTERNAL", task.businessId(), null, task.originalPlate(), evidence.save(image.getBytes()));
    }

    @GetMapping("/tasks/{id}")
    public FaceTask status(@RequestHeader(value = "X-Service-Key", required = false) String key,
                           @PathVariable String id) {
        require(properties.face(), properties.taskKey(), key);
        FaceTask task = service.task(id);
        if (!"EXTERNAL".equals(task.getOrigin())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
        }
        return task;
    }

    @PostMapping("/linked-tasks")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void linked(@RequestHeader(value = "X-Service-Key", required = false) String key,
                       @Valid @RequestBody LinkedTask task) {
        require(properties.face() && TrafficService.hasText(properties.bypassUrl()), properties.taskKey(), key);
        service.submit("BYPASS", task.taskId(), task.warningId(), task.originalPlate(), null);
    }

    @GetMapping("/evidence/{warningId}/{taskId}")
    public ResponseEntity<FileSystemResource> original(@RequestHeader(value = "X-Service-Key", required = false) String key,
                                                        @PathVariable String warningId, @PathVariable String taskId) {
        require(properties.bypass() && TrafficService.hasText(properties.faceUrl()), properties.imageKey(), key);
        Warning warning = service.warning(warningId);
        if (!Objects.equals(taskId, warning.getTaskId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "该任务未关联原图");
        }
        return evidence.response(warning.getImage());
    }

    @PostMapping("/results")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void result(@RequestHeader(value = "X-Service-Key", required = false) String key,
                       @Valid @RequestBody Recognition result) {
        require(properties.bypass() && TrafficService.hasText(properties.faceUrl()), properties.resultKey(), key);
        service.applyRecognition(result);
    }

    private void require(boolean available, String expected, String actual) {
        if (!available || !TrafficService.hasText(expected)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "接口未启用");
        }
        if (actual == null || !MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
            actual.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "服务认证失败");
        }
    }
}
