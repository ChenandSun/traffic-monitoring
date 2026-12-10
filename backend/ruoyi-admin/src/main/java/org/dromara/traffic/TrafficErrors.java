package org.dromara.traffic;

import org.dromara.common.core.domain.R;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

@org.springframework.context.annotation.Profile("traffic")
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {TrafficIntegrationController.class, TrafficAdminController.class})
public class TrafficErrors {
    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<R<Void>> status(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(R.fail(error.getStatusCode().value(), error.getReason()));
    }

    @ExceptionHandler({MethodArgumentNotValidException.class, MissingServletRequestPartException.class,
        org.springframework.http.converter.HttpMessageNotReadableException.class})
    ResponseEntity<R<Void>> invalid(Exception error) {
        String message = error instanceof MethodArgumentNotValidException invalid && invalid.getFieldError() != null
            ? "字段无效：" + invalid.getFieldError().getField()
            : "请求内容或图片缺失";
        return ResponseEntity.badRequest().body(R.fail(HttpStatus.BAD_REQUEST.value(), message));
    }
}
