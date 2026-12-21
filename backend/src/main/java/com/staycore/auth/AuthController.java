package com.staycore.auth;

import static com.staycore.common.Access.*;
import java.util.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import com.staycore.user.Users;
import com.staycore.auth.AuthService.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AuthService auth;
    private final Users users;
    public AuthController(AuthService auth,Users users){ this.auth=auth;this.users=users; }

    @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED)
    public Object register(@Valid @RequestBody Users.Signup s){ return users.create(s,"GUEST"); }
    @PostMapping("/login")
    public ResponseEntity<Session> login(@Valid @RequestBody Credentials s){ return auth.login(s); }
    @PostMapping("/refresh")
    public ResponseEntity<Session> refresh(@CookieValue(defaultValue="") String refresh,@RequestHeader("X-StayCore") String header){
        return auth.refresh(refresh,false);
    }
    @PostMapping("/logout")
    public ResponseEntity<Session> logout(@CookieValue(defaultValue="") String refresh,@RequestHeader("X-StayCore") String header){
        return auth.refresh(refresh,true);
    }
    @PostMapping("/logout-all") public void logoutAll(){ auth.revoke(actor()); }
    @GetMapping("/me") public Object me(){ return users.get(actor()); }
    @PostMapping("/change-password") public void change(@Valid @RequestBody Password p){ auth.change(p); }
    @PostMapping("/forgot-password") public void forgot(@Valid @RequestBody EmailRequest r){ auth.forgot(r.email()); }
    @PostMapping("/reset-password") public void reset(@Valid @RequestBody Reset r){ auth.reset(r); }
}
