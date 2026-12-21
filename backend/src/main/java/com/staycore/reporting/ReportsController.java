package com.staycore.reporting;

import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.*;

@RestController
@RequestMapping("/api/v1")
public class ReportsController {
    private final Reports service;
    public ReportsController(Reports service){this.service=service;}

    @GetMapping("/admin/dashboard/summary") @PreAuthorize("hasRole('ADMIN')")
    public Object summary(){
        return service.summary();
    }

    @GetMapping("/admin/reports/revenue/export") @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<String> csv(){
        return service.csv();
    }

    @GetMapping("/admin/reports/occupancy") @PreAuthorize("hasRole('ADMIN')")
    public Object occupancy(){
        return service.report("occupancy");
    }

    @GetMapping("/admin/reports/revenue") @PreAuthorize("hasRole('ADMIN')")
    public Object revenue(){
        return service.report("revenue");
    }

    @GetMapping("/admin/reports/top-room-types") @PreAuthorize("hasRole('ADMIN')")
    public Object toproomtypes(){
        return service.report("top-room-types");
    }

    @GetMapping("/admin/reports/bookings") @PreAuthorize("hasRole('ADMIN')")
    public Object bookings(){
        return service.report("bookings");
    }

    @GetMapping("/admin/reports/cancellations") @PreAuthorize("hasRole('ADMIN')")
    public Object cancellations(){
        return service.report("cancellations");
    }

    @GetMapping("/admin/reports/refunds") @PreAuthorize("hasRole('ADMIN')")
    public Object refunds(){
        return service.report("refunds");
    }

    @GetMapping("/admin/reports/payment-summary") @PreAuthorize("hasRole('ADMIN')")
    public Object paymentsummary(){
        return service.report("payment-summary");
    }
}
