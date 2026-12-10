package org.dromara.traffic;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import lombok.RequiredArgsConstructor;
import org.dromara.common.json.utils.JsonUtils;
import org.dromara.traffic.mapper.JobMapper;
import org.dromara.traffic.model.TrafficApi.AlgorithmResult;
import org.dromara.traffic.model.TrafficApi.LinkedTask;
import org.dromara.traffic.model.TrafficData.FaceTask;
import org.dromara.traffic.model.TrafficData.Job;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

@org.springframework.context.annotation.Profile("traffic")
@Component
@RequiredArgsConstructor
public class TrafficWorker {
    private static final int MAX_ATTEMPTS = 6;
    private final JobMapper jobs;
    private final TrafficService service;
    private final TrafficProperties properties;
    private final EvidenceStore evidence;
    private final TransactionTemplate transaction;
    private final RestClient client = httpClient();

    @Scheduled(fixedDelayString = "${traffic.poll-interval-ms:1000}")
    public void run() {
        for (int index = 0; index < 12; index++) {
            Job job = transaction.execute(status -> claim());
            if (job == null) {
                return;
            }
            Outcome outcome;
            try {
                outcome = execute(job);
            } catch (Exception exception) {
                outcome = new Outcome(null, null, failure(job.getKind(), exception));
            }
            Outcome completed = outcome;
            transaction.executeWithoutResult(status -> finish(job, completed));
        }
    }

    private Job claim() {
        LocalDateTime now = TrafficService.now();
        Job job = jobs.selectOne(new LambdaQueryWrapper<Job>()
            .and(criteria -> criteria.nested(ready -> ready.eq(Job::getStatus, "READY").le(Job::getNextRun, now))
                .or(active -> active.eq(Job::getStatus, "RUNNING").le(Job::getLeaseUntil, now)))
            .orderByAsc(Job::getNextRun, Job::getId)
            .last("LIMIT 1 FOR UPDATE SKIP LOCKED"));
        if (job == null) {
            return null;
        }
        job.setAttempts(job.getAttempts() + 1);
        job.setStatus("RUNNING");
        job.setLeaseUntil(now.plusMinutes(2));
        jobs.updateById(job);
        return job;
    }

    private Outcome execute(Job job) throws IOException {
        switch (job.getKind()) {
            case "DISPATCH" -> post(properties.faceUrl() + "/traffic/integration/linked-tasks",
                properties.taskKey(), job.getPayload());
            case "CALLBACK" -> post(properties.bypassUrl() + "/traffic/integration/results",
                properties.resultKey(), job.getPayload());
            case "PUBLISH" -> post(properties.primaryUrl(), properties.primaryKey(), job.getPayload());
            case "ALGORITHM" -> {
                return recognize(service.task(job.getReferenceId()));
            }
            default -> throw new IllegalStateException("Unknown job type");
        }
        return new Outcome(null, null, null);
    }

    private Outcome recognize(FaceTask task) throws IOException {
        if (!TrafficService.hasText(properties.algorithmUrl())) {
            throw new IllegalStateException("缺少车脸识别算法地址");
        }
        String imageId = task.getImage();
        byte[] image;
        if (imageId == null) {
            image = client.get().uri(properties.bypassUrl() + "/traffic/integration/evidence/{warningId}/{taskId}",
                    task.getWarningId(), task.getId())
                .header("X-Service-Key", properties.imageKey())
                .exchange((request, response) -> {
                    if (!response.getStatusCode().is2xxSuccessful()) {
                        throw new IOException("Evidence HTTP " + response.getStatusCode().value());
                    }
                    return response.getBody().readNBytes(EvidenceStore.MAX_BYTES + 1);
                });
            imageId = evidence.save(image);
        } else {
            image = evidence.bytes(imageId);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("taskId", task.getId());
        body.put("originalPlate", task.getOriginalPlate());
        body.put("imageBase64", Base64.getEncoder().encodeToString(image));
        AlgorithmResult result = client.post().uri(properties.algorithmUrl())
            .header("X-Service-Key", properties.algorithmKey())
            .contentType(MediaType.APPLICATION_JSON).body(JsonUtils.toJsonString(body))
            .exchange((request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new IOException("Algorithm HTTP " + response.getStatusCode().value());
                }
                byte[] bytes = response.getBody().readNBytes(65537);
                if (bytes.length > 65536) {
                    throw new IOException("Algorithm response exceeds limit");
                }
                return JsonUtils.parseObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8), AlgorithmResult.class);
            });
        if (result == null || (result.plate() != null && result.plate().length() > 20)
            || (result.confidence() != null && (result.confidence().signum() < 0
            || result.confidence().compareTo(BigDecimal.ONE) > 0))) {
            throw new IOException("Invalid algorithm result");
        }
        return new Outcome(result, imageId, null);
    }

    private void post(String url, String key, String payload) {
        client.post().uri(url).header("X-Service-Key", key).contentType(MediaType.APPLICATION_JSON)
            .body(payload).exchange((request, response) -> {
                if (!response.getStatusCode().is2xxSuccessful()) {
                    throw new IOException("Destination HTTP " + response.getStatusCode().value());
                }
                return true;
            });
    }

    private void finish(Job claimed, Outcome outcome) {
        Job current = jobs.selectOne(new LambdaQueryWrapper<Job>()
            .eq(Job::getId, claimed.getId()).last("FOR UPDATE"));
        if (current == null || !"RUNNING".equals(current.getStatus())
            || !current.getAttempts().equals(claimed.getAttempts())) {
            return;
        }
        boolean retryForever = "PUBLISH".equals(current.getKind()) || "CALLBACK".equals(current.getKind());
        boolean failed = outcome.error() != null;
        boolean retry = failed && (retryForever || current.getAttempts() < MAX_ATTEMPTS);
        if (!retry) {
            if ("DISPATCH".equals(current.getKind())) {
                LinkedTask request = JsonUtils.parseObject(current.getPayload(), LinkedTask.class);
                service.dispatchCompleted(current.getReferenceId(), request.taskId(), outcome.error());
            } else if ("ALGORITHM".equals(current.getKind())) {
                service.completeTask(current.getReferenceId(), outcome.result(), outcome.image(), outcome.error());
            }
        }
        if (!retry && !failed) {
            jobs.deleteById(current.getId());
            return;
        }
        long backoff = Math.min(300, 2L << Math.min(8, current.getAttempts() - 1));
        new LambdaUpdateChainWrapper<>(jobs).eq(Job::getId, current.getId())
            .set(Job::getStatus, retry ? "READY" : "FAILED")
            .set(Job::getLastError, outcome.error())
            .set(Job::getLeaseUntil, null)
            .set(Job::getNextRun, TrafficService.now().plusSeconds(backoff)).update();
    }

    private String failure(String kind, Exception exception) {
        String message = exception.getMessage();
        if (message != null && (message.matches("(Algorithm|Evidence|Destination) HTTP [0-9]{3}")
            || message.equals("缺少车脸识别算法地址") || message.equals("Invalid algorithm result"))) {
            return message;
        }
        return kind + " 调用失败（" + exception.getClass().getSimpleName() + "）";
    }

    private static RestClient httpClient() {
        HttpClient transport = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4))
            .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofSeconds(12));
        return RestClient.builder().requestFactory(factory).build();
    }

    private record Outcome(AlgorithmResult result, String image, String error) {
    }
}
