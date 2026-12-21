package com.staycore.notification;

import java.util.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/v1")
public class NotificationController {
    private final Inbox service;
    public NotificationController(Inbox service){this.service=service;}

    @GetMapping("/notifications/me")
    public Object mine(@RequestParam(defaultValue="0") int page){
        return service.mine(page);
    }

    @GetMapping("/notifications/me/unread-count")
    public Object count(){
        return service.count();
    }

    @PatchMapping("/notifications/{id}/read")
    public void read(@PathVariable UUID id){
        service.read(id);
    }

    @PatchMapping("/notifications/read-all")
    public void all(){
        service.read(null);
    }

    @GetMapping("/admin/notifications/failed") @PreAuthorize("hasRole('ADMIN')")
    public Object failed(){
        return service.failed();
    }

    @PostMapping("/admin/notifications/{id}/retry") @PreAuthorize("hasRole('ADMIN')")
    public void retry(@PathVariable UUID id){
        service.retry(id);
    }
}
