package com.staycore.payment;

import java.util.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.*;

@RestController
@RequestMapping("/api/v1")
public class PaymentController {
    private final Payments service;
    public PaymentController(Payments service){this.service=service;}

    @PostMapping("/bookings/{id}/payments") @ResponseStatus(HttpStatus.CREATED)
    public Object createPayment(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key){
        return service.begin(id,key);
    }

    @GetMapping("/bookings/{id}/payments")
    public Object list(@PathVariable UUID id){
        return service.list(id);
    }

    @GetMapping("/payments/{id}")
    public Object get(@PathVariable UUID id){
        return service.get(id);
    }

    @GetMapping("/payments/{id}/status")
    public Object status(@PathVariable UUID id){
        return service.get(id);
    }

    @PostMapping("/payments/{id}/refunds") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createRefund(@PathVariable UUID id, @Valid @RequestBody Payments.Refund body, @RequestHeader("Idempotency-Key") String key){
        return service.request(id,body,key);
    }

    @GetMapping("/payments/{id}/refunds")
    public Object refunds(@PathVariable UUID id){
        return service.refunds(id);
    }

    @GetMapping("/refunds/{id}")
    public Object refund(@PathVariable UUID id){
        return service.refund(id);
    }

    @PostMapping("/payments/{id}/reconcile") @PreAuthorize("hasRole('ADMIN')")
    public Object reconcile(@PathVariable UUID id){
        return service.reconcile(id);
    }
}
