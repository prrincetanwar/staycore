package com.staycore.audit;

import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/v1")
public class AuditController {
    private final Audit service;
    public AuditController(Audit service){this.service=service;}

    @GetMapping("/admin/audit-logs") @PreAuthorize("hasRole('ADMIN')")
    public Object all(@RequestParam(defaultValue="0") int page){
        return service.list(null,null,null,page);
    }

    @GetMapping("/admin/audit-logs/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object get(@PathVariable long id){
        return service.one(id);
    }

    @GetMapping("/admin/audit-logs/users/{userId}") @PreAuthorize("hasRole('ADMIN')")
    public Object user(@PathVariable UUID userId, @RequestParam(defaultValue="0") int page){
        return service.list(userId,null,null,page);
    }

    @GetMapping("/admin/audit-logs/entities/{type}/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object entity(@PathVariable String type, @PathVariable UUID id, @RequestParam(defaultValue="0") int page){
        return service.list(null,type,id,page);
    }
}
