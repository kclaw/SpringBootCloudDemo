package com.example.orderservice.interfaces.rest;

import com.example.orderservice.domain.exception.CustomerDirectoryUnavailableException;
import com.example.orderservice.domain.exception.CustomerNotFoundException;
import com.example.orderservice.domain.exception.InactiveCustomerException;
import com.example.orderservice.domain.exception.InsufficientStockException;
import com.example.orderservice.domain.exception.InvalidOrderStateException;
import com.example.orderservice.domain.exception.OrderNotFoundException;
import com.example.orderservice.domain.exception.PriceMismatchException;
import com.example.orderservice.domain.exception.UnknownProductException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(CustomerNotFoundException.class)
    public ProblemDetail customerNotFound(CustomerNotFoundException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        detail.setTitle("Customer not found");
        return detail;
    }

    @ExceptionHandler(OrderNotFoundException.class)
    public ProblemDetail orderNotFound(OrderNotFoundException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        detail.setTitle("Order not found");
        return detail;
    }

    @ExceptionHandler(UnknownProductException.class)
    public ProblemDetail productNotFound(UnknownProductException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        detail.setTitle("Product not found");
        return detail;
    }

    @ExceptionHandler(InactiveCustomerException.class)
    public ProblemDetail inactive(InactiveCustomerException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        detail.setTitle("Customer inactive");
        return detail;
    }

    @ExceptionHandler(InsufficientStockException.class)
    public ProblemDetail insufficientStock(InsufficientStockException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        detail.setTitle("Insufficient stock");
        detail.setProperty("productId", e.productId().value());
        detail.setProperty("requested", e.requested());
        detail.setProperty("available", e.available());
        return detail;
    }

    @ExceptionHandler(PriceMismatchException.class)
    public ProblemDetail priceMismatch(PriceMismatchException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        detail.setTitle("Price changed");
        detail.setProperty("productId", e.productId().value());
        return detail;
    }

    @ExceptionHandler(InvalidOrderStateException.class)
    public ProblemDetail invalidState(InvalidOrderStateException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        detail.setTitle("Invalid order state");
        detail.setProperty("currentStatus", e.currentStatus().name());
        return detail;
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail concurrentUpdate(OptimisticLockingFailureException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "the order or stock was changed concurrently; retry the request");
        detail.setTitle("Concurrent update");
        return detail;
    }

    @ExceptionHandler(CustomerDirectoryUnavailableException.class)
    public ProblemDetail unavailable(CustomerDirectoryUnavailableException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
        detail.setTitle("Customer directory unavailable");
        return detail;
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail badRequest(IllegalArgumentException e) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
        detail.setTitle("Invalid request");
        return detail;
    }
}
