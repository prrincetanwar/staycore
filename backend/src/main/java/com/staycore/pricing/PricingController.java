package com.staycore.pricing;

import java.util.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.*;

@RestController
@RequestMapping("/api/v1")
public class PricingController {
    private final Rules service;
    public PricingController(Rules service){this.service=service;}

    @GetMapping("/pricing-rules") @PreAuthorize("hasRole('ADMIN')")
    public Object listRule(){
        return service.listRule(null);
    }

    @GetMapping("/pricing-rules/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object readRule(@PathVariable UUID id){
        return service.listRule(id);
    }

    @PostMapping("/pricing-rules") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createRule(@Valid @RequestBody Rules.Rule body){
        return service.saveRule(null,body);
    }

    @PatchMapping("/pricing-rules/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object updateRule(@PathVariable UUID id, @Valid @RequestBody Rules.Rule body){
        return service.saveRule(id,body);
    }

    @DeleteMapping("/pricing-rules/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object deleteRule(@PathVariable UUID id){
        return service.saveRule(id,null);
    }

    @GetMapping("/tax-rules") @PreAuthorize("hasRole('ADMIN')")
    public Object listTax(){
        return service.listTax(null);
    }

    @GetMapping("/tax-rules/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object readTax(@PathVariable UUID id){
        return service.listTax(id);
    }

    @PostMapping("/tax-rules") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createTax(@Valid @RequestBody Rules.Tax body){
        return service.saveTax(null,body);
    }

    @PatchMapping("/tax-rules/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object updateTax(@PathVariable UUID id, @Valid @RequestBody Rules.Tax body){
        return service.saveTax(id,body);
    }

    @DeleteMapping("/tax-rules/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object deleteTax(@PathVariable UUID id){
        return service.saveTax(id,null);
    }

    @GetMapping("/coupons") @PreAuthorize("hasRole('ADMIN')")
    public Object listCoupon(){
        return service.listCoupon(null);
    }

    @GetMapping("/coupons/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object readCoupon(@PathVariable UUID id){
        return service.listCoupon(id);
    }

    @PostMapping("/coupons") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createCoupon(@Valid @RequestBody Rules.Coupon body){
        return service.saveCoupon(null,body);
    }

    @PatchMapping("/coupons/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object updateCoupon(@PathVariable UUID id, @Valid @RequestBody Rules.Coupon body){
        return service.saveCoupon(id,body);
    }

    @DeleteMapping("/coupons/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object deleteCoupon(@PathVariable UUID id){
        return service.saveCoupon(id,null);
    }

    @GetMapping("/coupons/{id}/redemptions") @PreAuthorize("hasRole('ADMIN')")
    public Object usage(@PathVariable UUID id){
        return service.usage(id);
    }
}
