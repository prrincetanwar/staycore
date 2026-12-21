package com.staycore.billing;

import java.util.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.*;

@RestController
@RequestMapping("/api/v1")
public class BillController {
    private final Billing service;
    public BillController(Billing service){this.service=service;}

    @GetMapping("/bookings/{id}/bill")
    public Object bill(@PathVariable UUID id){
        return service.bill(id);
    }

    @GetMapping("/bookings/{id}/charges")
    public Object charges(@PathVariable UUID id){
        return service.charges(id);
    }

    @PostMapping("/bookings/{id}/charges") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')") @ResponseStatus(HttpStatus.CREATED)
    public Object createCharge(@PathVariable UUID id, @Valid @RequestBody Billing.Charge body, @RequestHeader("Idempotency-Key") String key){
        return service.change(id,null,body,key);
    }

    @PatchMapping("/charges/{id}") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object update(@PathVariable UUID id, @Valid @RequestBody Billing.Charge body, @RequestHeader("Idempotency-Key") String key){
        return service.change(null,id,body,key);
    }

    @DeleteMapping("/charges/{id}") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object remove(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key){
        return service.change(null,id,null,key);
    }

    @PostMapping("/bookings/{id}/invoices") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object request(@PathVariable UUID id){
        return service.request(id);
    }

    @GetMapping("/bookings/{id}/invoices")
    public Object list(@PathVariable UUID id){
        return service.list(id);
    }

    @GetMapping("/invoices/{id}")
    public Object invoice(@PathVariable UUID id){
        return service.invoice(id);
    }

    @GetMapping("/invoices/{id}/pdf")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id){
        return service.pdf(id);
    }

    @PostMapping("/invoices/{id}/email")
    public void email(@PathVariable UUID id){
        service.email(id);
    }
}
