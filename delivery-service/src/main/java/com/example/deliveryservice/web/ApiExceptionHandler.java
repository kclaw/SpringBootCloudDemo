package com.example.deliveryservice.web;

import com.example.deliveryservice.client.NotificationFeedUnavailableException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Keeps upstream failures explicit for the SPA instead of leaking a 500. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(NotificationFeedUnavailableException.class)
    public ResponseEntity<ProblemDetail> unavailable(NotificationFeedUnavailableException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(
                HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        detail.setTitle("Notification feed unavailable");
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, "5")
                .body(detail);
    }
}
