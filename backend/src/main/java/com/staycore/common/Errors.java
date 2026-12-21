package com.staycore.common;

import java.util.*;
import java.time.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.dao.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.ErrorResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.converter.HttpMessageNotReadableException;

@RestControllerAdvice
public class Errors {
    @ExceptionHandler(Exception.class)
    ProblemDetail handle(Exception ex) {
        int status=500;
        String code="INTERNAL_ERROR";
        if(ex instanceof ResponseStatusException e) {
            status=e.getStatusCode().value(); code=e.getReason();
        } else if(ex instanceof EmptyResultDataAccessException) {
            status=404; code="NOT_FOUND";
        } else if(ex instanceof DataIntegrityViolationException e) {
            String state=e.getMostSpecificCause() instanceof java.sql.SQLException s?s.getSQLState():"";
            status="23514".equals(state)?400:409;
            code="23P01".equals(state)?"ROOM_UNAVAILABLE":"DATA_CONFLICT";
        } else if(ex instanceof ConcurrencyFailureException) {
            status=409; code="CONCURRENT_CHANGE";
        } else if(ex instanceof AccessDeniedException) {
            status=403; code="FORBIDDEN";
        } else if(ex instanceof ErrorResponse e) {
            status=e.getStatusCode().value(); code="REQUEST_REJECTED";
        } else if(ex instanceof IllegalArgumentException || ex instanceof HttpMessageNotReadableException
            || ex instanceof jakarta.validation.ConstraintViolationException) {
            status=400; code="INVALID_INPUT";
        } else {
            org.slf4j.LoggerFactory.getLogger(Errors.class).error("Request failed",ex);
        }
        var p=ProblemDetail.forStatusAndDetail(HttpStatusCode.valueOf(status),code);
        p.setProperty("errorCode",code);
        p.setProperty("correlationId",org.slf4j.MDC.get("correlationId"));
        p.setProperty("timestamp",Instant.now());
        return p;
    }
}
