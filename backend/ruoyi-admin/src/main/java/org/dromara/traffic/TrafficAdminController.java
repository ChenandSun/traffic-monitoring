package org.dromara.traffic;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.dromara.common.core.domain.R;
import org.dromara.common.log.annotation.Log;
import org.dromara.common.log.enums.BusinessType;
import org.dromara.common.satoken.utils.LoginHelper;
import org.dromara.traffic.mapper.JobMapper;
import org.dromara.traffic.model.TrafficApi.Review;
import org.dromara.traffic.model.TrafficData.Job;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@org.springframework.context.annotation.Profile("traffic")
@RestController
@RequestMapping("/traffic/admin")
@RequiredArgsConstructor
public class TrafficAdminController {
    private final TrafficService service;
    private final TrafficProperties properties;
    private final EvidenceStore evidence;
    private final JobMapper jobs;

    @GetMapping("/summary")
    @SaCheckPermission(value = {"traffic:warning:list", "traffic:face:list"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public R<?> summary() {
        return R.ok(service.summary());
    }

    @GetMapping("/warnings")
    @SaCheckPermission("traffic:warning:list")
    public R<?> warnings(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
                         @RequestParam(required = false) String q, @RequestParam(required = false) String status,
                         @RequestParam(required = false) String reviewStatus) {
        require(properties.bypass());
        return R.ok(service.warningPage(Math.max(page, 1), limit(size), q, status, reviewStatus));
    }

    @GetMapping("/warnings/{id}")
    @SaCheckPermission("traffic:warning:list")
    public R<?> warning(@PathVariable String id) {
        require(properties.bypass());
        return R.ok(service.warning(id));
    }

    @GetMapping("/warnings/{id}/image")
    @SaCheckPermission("traffic:warning:list")
    public ResponseEntity<FileSystemResource> warningImage(@PathVariable String id) {
        require(properties.bypass());
        return evidence.response(service.warning(id).getImage());
    }

    @PostMapping("/warnings/{id}/review")
    @SaCheckPermission("traffic:warning:review")
    @Log(title = "绕行预警复核", businessType = BusinessType.UPDATE)
    public R<?> review(@PathVariable String id, @Valid @RequestBody Review input) {
        require(properties.bypass());
        return R.ok(service.review(id, input, LoginHelper.getUsername()));
    }

    @PostMapping("/warnings/{id}/retry")
    @SaCheckPermission("traffic:warning:review")
    @Log(title = "绕行预警复识重试", businessType = BusinessType.UPDATE)
    public R<?> retryWarning(@PathVariable String id) {
        require(properties.bypass());
        return R.ok(service.retryWarning(id));
    }

    @GetMapping("/tasks")
    @SaCheckPermission("traffic:face:list")
    public R<?> tasks(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
                      @RequestParam(required = false) String q, @RequestParam(required = false) String status) {
        require(properties.face());
        return R.ok(service.facePage(Math.max(page, 1), limit(size), q, status));
    }

    @GetMapping("/tasks/{id}")
    @SaCheckPermission("traffic:face:list")
    public R<?> task(@PathVariable String id) {
        require(properties.face());
        return R.ok(service.task(id));
    }

    @GetMapping("/tasks/{id}/image")
    @SaCheckPermission("traffic:face:list")
    public ResponseEntity<FileSystemResource> taskImage(@PathVariable String id) {
        require(properties.face());
        return evidence.response(service.task(id).getImage());
    }

    @PostMapping("/tasks/{id}/retry")
    @SaCheckPermission("traffic:face:retry")
    @Log(title = "车脸任务重试", businessType = BusinessType.UPDATE)
    public R<?> retryTask(@PathVariable String id) {
        require(properties.face());
        return R.ok(service.retryTask(id));
    }

    @GetMapping("/queue")
    @SaCheckPermission("traffic:queue:list")
    public R<?> queue(@RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size) {
        Page<Map<String, Object>> result = jobs.selectMapsPage(Page.of(Math.max(1, page), limit(size)),
            new LambdaQueryWrapper<Job>().select(Job::getId, Job::getKind, Job::getReferenceId, Job::getStatus,
                Job::getAttempts, Job::getLastError, Job::getNextRun, Job::getLeaseUntil)
                .orderByDesc(Job::getAttempts).orderByAsc(Job::getNextRun));
        return R.ok(result);
    }

    private int limit(int size) {
        return Math.max(1, Math.min(size, 100));
    }

    private void require(boolean available) {
        if (!available) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "当前部署未启用该功能");
        }
    }
}
