package com.staycore.user;

import static com.staycore.common.Access.*;
import java.util.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
@RestController
@RequestMapping("/api/v1/users")
public class UserController {
    private final Users users;
    public UserController(Users users){this.users=users;}
    @GetMapping("/me") public Object me(){return users.get(actor());}
    @PatchMapping("/me") public Object update(@Valid @RequestBody Users.Profile p){return users.update(p);}
    @GetMapping @PreAuthorize("hasRole('ADMIN')")
    public Object list(@RequestParam(defaultValue="0") int page){return users.list("",false,page);}
    @GetMapping("/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object get(@PathVariable UUID id){return users.get(id);}
    @PostMapping("/staff") @PreAuthorize("hasRole('ADMIN')")
    public Object staff(@Valid @RequestBody Users.Signup s){return users.create(s,"RECEPTIONIST");}
    @PostMapping("/guests") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object guest(@Valid @RequestBody Users.Signup s){return users.create(s,"GUEST");}
    @GetMapping("/guests/search") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object search(@RequestParam String email){return users.list(email,true,0);}
    @PatchMapping("/{id}/role") @PreAuthorize("hasRole('ADMIN')")
    public Object role(@PathVariable UUID id,@RequestParam String role){return users.manage(id,role,null);}
    @PatchMapping("/{id}/status") @PreAuthorize("hasRole('ADMIN')")
    public Object status(@PathVariable UUID id,@RequestParam boolean enabled){return users.manage(id,null,enabled);}
}
