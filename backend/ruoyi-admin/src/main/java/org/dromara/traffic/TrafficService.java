package org.dromara.traffic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.traffic.mapper.FaceTaskMapper;
import org.dromara.traffic.mapper.JobMapper;
import org.dromara.traffic.mapper.WarningMapper;
import org.dromara.traffic.model.TrafficApi.*;
import org.dromara.traffic.model.TrafficData.FaceTask;
import org.dromara.traffic.model.TrafficData.Job;
import org.dromara.traffic.model.TrafficData.Warning;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

@org.springframework.context.annotation.Profile("traffic")
@Service
@RequiredArgsConstructor
public class TrafficService {
    private final WarningMapper warnings;
    private final FaceTaskMapper tasks;
    private final JobMapper jobs;
    private final TrafficProperties properties;

    @Transactional
    public Warning detect(Detection input, String image) {
        Warning warning = new Warning();
        warning.setId(id());
        warning.setSource(input.source());
        warning.setSourceEventId(input.eventId());
        warning.setLocation(input.location());
        warning.setOccurredAt(input.occurredAt());
        warning.setOriginalPlate(normalize(input.plate()));
        warning.setOriginalConfidence(input.confidence());
        warning.setImage(image);
        warning.setCreatedAt(now());
        warning.setRevision(1L);
        if (confident(warning.getOriginalPlate(), input.confidence())) {
            warning.setRecognitionStatus("NOT_REQUIRED");
            warning.setReviewStatus("NOT_REQUIRED");
        } else if (hasText(properties.faceUrl())) {
            warning.setRecognitionStatus("QUEUED");
            warning.setReviewStatus("WAITING_RECOGNITION");
            warning.setTaskId(id());
        } else {
            warning.setRecognitionStatus("NOT_CONFIGURED");
            warning.setReviewStatus("PENDING");
        }
        warnings.insertOnce(warning);
        Warning saved = warnings.selectOne(new LambdaQueryWrapper<Warning>()
            .eq(Warning::getSource, input.source()).eq(Warning::getSourceEventId, input.eventId())
            .last("FOR UPDATE"));
        if (warning.getId().equals(saved.getId())) {
            if (saved.getTaskId() != null) {
                enqueueRecognition(saved);
            }
            publish(saved);
        }
        return saved;
    }


    @Transactional
    public FaceTask submit(String origin, String externalId, String warningId, String originalPlate, String image) {
        FaceTask task = new FaceTask();
        task.setId("BYPASS".equals(origin) ? externalId : id());
        task.setOrigin(origin);
        task.setExternalId(externalId);
        task.setWarningId(warningId);
        task.setOriginalPlate(normalize(originalPlate));
        task.setImage(image);
        task.setStatus("QUEUED");
        task.setCreatedAt(now());
        task.setUpdatedAt(task.getCreatedAt());
        tasks.insertOnce(task);
        FaceTask saved = tasks.selectOne(new LambdaQueryWrapper<FaceTask>()
            .eq(FaceTask::getOrigin, origin).eq(FaceTask::getExternalId, externalId).last("FOR UPDATE"));
        if (!java.util.Objects.equals(saved.getWarningId(), warningId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "任务编号已关联其他预警");
        }
        if ("QUEUED".equals(saved.getStatus()) && jobs.selectCount(new LambdaQueryWrapper<Job>()
            .eq(Job::getKind, "ALGORITHM").eq(Job::getReferenceId, saved.getId())) == 0) {
            enqueue("ALGORITHM", saved.getId(), null);
        }
        return saved;
    }

    @Transactional
    public Warning review(String id, Review input, String operator) {
        Warning warning = lockedWarning(id);
        if (!warning.getRevision().equals(input.revision())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "预警已更新，请重新打开详情");
        }
        String plate = normalize(input.plate());
        if ("CONFIRMED".equals(input.decision()) && plate == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "确认号牌时必须填写号牌");
        }
        warning.setReviewStatus(input.decision());
        warning.setVerifiedPlate("CONFIRMED".equals(input.decision()) ? plate : null);
        warning.setReviewReason(input.reason().strip());
        warning.setReviewedBy(operator);
        warning.setReviewedAt(now());
        updateWarning(warning);
        return warning;
    }

    @Transactional
    public Warning retryWarning(String id) {
        Warning warning = lockedWarning(id);
        if (!hasText(properties.faceUrl()) || !"FAILED".equals(warning.getRecognitionStatus())
            || warning.getReviewedAt() != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前预警无法重新派发复识");
        }
        warning.setTaskId(id());
        warning.setRecognitionStatus("QUEUED");
        warning.setRecognitionError(null);
        warning.setReviewStatus("WAITING_RECOGNITION");
        enqueueRecognition(warning);
        updateWarning(warning);
        return warning;
    }

    @Transactional
    public FaceTask retryTask(String id) {
        FaceTask task = lockedTask(id);
        if (!"EXTERNAL".equals(task.getOrigin()) || !"FAILED".equals(task.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前任务无法重试");
        }
        Job job = jobs.selectOne(new LambdaQueryWrapper<Job>().eq(Job::getKind, "ALGORITHM")
            .eq(Job::getReferenceId, id).eq(Job::getStatus, "FAILED").last("FOR UPDATE"));
        if (job == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该任务尚未完成失败处理");
        }
        jobs.deleteById(job.getId());
        updateTask(task, "QUEUED", null, null, null);
        enqueue("ALGORITHM", id, null);
        return task;
    }

    @Transactional
    public void applyRecognition(Recognition result) {
        Warning warning = lockedWarning(result.warningId());
        if (!result.taskId().equals(warning.getTaskId())
            || !("QUEUED".equals(warning.getRecognitionStatus()) || "SUBMITTED".equals(warning.getRecognitionStatus())
            || "FAILED".equals(warning.getRecognitionStatus()))) {
            return;
        }
        if ("FAILED".equals(warning.getRecognitionStatus()) && "FAILED".equals(result.status())) {
            return;
        }
        if ("RECOGNIZED".equals(result.status()) && !confident(result.plate(), result.confidence())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "复识号牌或置信度无效");
        }
        warning.setRecognitionStatus(result.status());
        warning.setRecognizedPlate(normalize(result.plate()));
        warning.setRecognizedConfidence(result.confidence());
        warning.setRecognitionError(result.error());
        if (warning.getReviewedAt() == null) {
            warning.setReviewStatus("RECOGNIZED".equals(result.status()) ? "NOT_REQUIRED" : "PENDING");
        }
        updateWarning(warning);
    }

    void dispatchCompleted(String warningId, String taskId, String error) {
        Warning warning = lockedWarning(warningId);
        if (!taskId.equals(warning.getTaskId()) || !"QUEUED".equals(warning.getRecognitionStatus())) {
            return;
        }
        warning.setRecognitionStatus(error == null ? "SUBMITTED" : "FAILED");
        warning.setRecognitionError(error);
        if (error != null && warning.getReviewedAt() == null) {
            warning.setReviewStatus("PENDING");
        }
        updateWarning(warning);
    }

    void completeTask(String taskId, AlgorithmResult result, String image, String error) {
        FaceTask task = lockedTask(taskId);
        String plate = result == null ? null : normalize(result.plate());
        BigDecimal confidence = result == null ? null : result.confidence();
        String status = error != null ? "FAILED" : confident(plate, confidence) ? "RECOGNIZED" : "UNCONFIRMED";
        if (image != null) {
            task.setImage(image);
        }
        updateTask(task, status, plate, confidence, error);
        if ("BYPASS".equals(task.getOrigin())) {
            Recognition message = new Recognition(taskId, task.getWarningId(), status, plate, confidence, error);
            enqueue("CALLBACK", taskId, JsonUtils.toJsonString(message));
        }
    }

    public Warning warning(String id) {
        return require(warnings.selectById(id));
    }

    public FaceTask task(String id) {
        return require(tasks.selectById(id));
    }

    public IPage<Warning> warningPage(int page, int size, String text, String status, String reviewStatus) {
        return warnings.selectPage(Page.of(page, size), new LambdaQueryWrapper<Warning>()
            .and(hasText(text), wrapper -> wrapper.like(Warning::getOriginalPlate, text)
                .or().like(Warning::getRecognizedPlate, text).or().like(Warning::getVerifiedPlate, text)
                .or().eq(Warning::getSourceEventId, text).or().like(Warning::getLocation, text))
            .eq(hasText(status), Warning::getRecognitionStatus, status)
            .eq(hasText(reviewStatus), Warning::getReviewStatus, reviewStatus)
            .orderByDesc(Warning::getOccurredAt, Warning::getId));
    }

    public IPage<FaceTask> facePage(int page, int size, String text, String status) {
        return tasks.selectPage(Page.of(page, size), new LambdaQueryWrapper<FaceTask>()
            .and(hasText(text), wrapper -> wrapper.eq(FaceTask::getExternalId, text)
                .or().eq(FaceTask::getId, text).or().like(FaceTask::getOriginalPlate, text).or().like(FaceTask::getPlate, text))
            .eq(hasText(status), FaceTask::getStatus, status)
            .orderByDesc(FaceTask::getCreatedAt, FaceTask::getId));
    }

    public java.util.Map<String, Long> summary() {
        LocalDateTime today = now().toLocalDate().atStartOfDay();
        if (properties.bypass()) {
            return java.util.Map.of(
                "today", warnings.selectCount(new LambdaQueryWrapper<Warning>().ge(Warning::getCreatedAt, today)),
                "pending", warnings.selectCount(new LambdaQueryWrapper<Warning>().eq(Warning::getReviewStatus, "PENDING")),
                "working", warnings.selectCount(new LambdaQueryWrapper<Warning>().in(Warning::getRecognitionStatus, "QUEUED", "SUBMITTED")),
                "failed", warnings.selectCount(new LambdaQueryWrapper<Warning>().eq(Warning::getRecognitionStatus, "FAILED")));
        }
        return java.util.Map.of(
            "today", tasks.selectCount(new LambdaQueryWrapper<FaceTask>().ge(FaceTask::getCreatedAt, today)),
            "pending", tasks.selectCount(new LambdaQueryWrapper<FaceTask>().eq(FaceTask::getStatus, "UNCONFIRMED")),
            "working", tasks.selectCount(new LambdaQueryWrapper<FaceTask>().eq(FaceTask::getStatus, "QUEUED")),
            "failed", tasks.selectCount(new LambdaQueryWrapper<FaceTask>().eq(FaceTask::getStatus, "FAILED")));
    }

    private Warning lockedWarning(String id) {
        return require(warnings.selectOne(new LambdaQueryWrapper<Warning>().eq(Warning::getId, id).last("FOR UPDATE")));
    }

    private FaceTask lockedTask(String id) {
        return require(tasks.selectOne(new LambdaQueryWrapper<FaceTask>().eq(FaceTask::getId, id).last("FOR UPDATE")));
    }

    private <T> T require(T record) {
        if (record == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "记录不存在");
        }
        return record;
    }

    private void updateWarning(Warning warning) {
        warning.setRevision(warning.getRevision() + 1L);
        new LambdaUpdateChainWrapper<>(warnings).eq(Warning::getId, warning.getId())
            .set(Warning::getRevision, warning.getRevision())
            .set(Warning::getTaskId, warning.getTaskId())
            .set(Warning::getRecognitionStatus, warning.getRecognitionStatus())
            .set(Warning::getRecognizedPlate, warning.getRecognizedPlate())
            .set(Warning::getRecognizedConfidence, warning.getRecognizedConfidence())
            .set(Warning::getRecognitionError, warning.getRecognitionError())
            .set(Warning::getReviewStatus, warning.getReviewStatus())
            .set(Warning::getVerifiedPlate, warning.getVerifiedPlate())
            .set(Warning::getReviewReason, warning.getReviewReason())
            .set(Warning::getReviewedBy, warning.getReviewedBy())
            .set(Warning::getReviewedAt, warning.getReviewedAt())
            .update();
        publish(warning);
    }

    private void updateTask(FaceTask task, String status, String plate, BigDecimal confidence, String error) {
        task.setStatus(status);
        task.setPlate(plate);
        task.setConfidence(confidence);
        task.setError(error);
        task.setUpdatedAt(now());
        new LambdaUpdateChainWrapper<>(tasks).eq(FaceTask::getId, task.getId())
            .set(FaceTask::getImage, task.getImage()).set(FaceTask::getStatus, status)
            .set(FaceTask::getPlate, plate).set(FaceTask::getConfidence, confidence)
            .set(FaceTask::getError, error).set(FaceTask::getUpdatedAt, task.getUpdatedAt()).update();
    }

    private void publish(Warning warning) {
        if (hasText(properties.primaryUrl())) {
            enqueue("PUBLISH", warning.getId(), JsonUtils.toJsonString(warning));
        }
    }

    private void enqueueRecognition(Warning warning) {
        LinkedTask payload = new LinkedTask(warning.getTaskId(), warning.getId(), warning.getOriginalPlate());
        enqueue("DISPATCH", warning.getId(), JsonUtils.toJsonString(payload));
    }

    private void enqueue(String kind, String referenceId, String payload) {
        Job job = new Job();
        job.setId(id());
        job.setKind(kind);
        job.setReferenceId(referenceId);
        job.setPayload(payload);
        job.setStatus("READY");
        job.setAttempts(0);
        job.setNextRun(now());
        jobs.insert(job);
    }

    private boolean confident(String plate, BigDecimal confidence) {
        return hasText(plate) && confidence != null && confidence.compareTo(properties.confidenceThreshold()) >= 0;
    }

    private String normalize(String plate) {
        return hasText(plate) ? plate.strip().toUpperCase(java.util.Locale.ROOT) : null;
    }

    static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    private String id() {
        return UUID.randomUUID().toString();
    }
}
