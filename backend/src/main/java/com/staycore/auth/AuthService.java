package com.staycore.auth;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import java.time.*;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.beans.factory.annotation.Value;

@Service
@Transactional
public class AuthService {
    private final Db db;
    private final BCryptPasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final boolean secure;
    public AuthService(Db db,BCryptPasswordEncoder passwords,JwtEncoder encoder,@Value("${app.secure}") boolean secure) {
        this.db=db; this.passwords=passwords; this.encoder=encoder; this.secure=secure;
    }
    public record Credentials(@Email @NotBlank String email,@NotBlank @Size(max=72) String password){}
    public record Password(@NotBlank String current,@Size(min=10,max=72) @NotNull String password){}
    public record Reset(@NotBlank String token,@Size(min=10,max=72) @NotNull String password){}
    public record EmailRequest(@Email @NotBlank String email){}
    public record Session(String accessToken,String role,UUID id){}

    private ResponseCookie cookie(String value,long seconds){
        return ResponseCookie.from("refresh",value).httpOnly(true).secure(secure).sameSite("Strict")
            .path("/api/v1/auth").maxAge(seconds).build();
    }
    private ResponseEntity<Session> issue(UUID id,UUID family) {
        var u=db.one("select role,token_version from users where enabled and id=? for update",id);
        var now=Instant.now();
        var claims=JwtClaimsSet.builder().issuer("staycore").issuedAt(now).expiresAt(now.plusSeconds(900))
            .subject(id.toString()).claim("role",u.get("role")).claim("ver",u.get("token_version")).build();
        String token=encoder.encode(JwtEncoderParameters.from(claims)).getTokenValue();
        String refresh=UUID.randomUUID()+"."+UUID.randomUUID();
        db.update("insert into refresh_tokens values(?,?,?,now()+interval '7 days',null)",hash(refresh),id,family);
        return ResponseEntity.ok().header("Set-Cookie",cookie(refresh,604800).toString())
            .body(new Session(token,(String)u.get("role"),id));
    }
    public ResponseEntity<Session> login(Credentials c) {
        var rows=db.list("select id,password_hash from users where email=lower(?) and enabled for update",c.email());
        if(rows.isEmpty() || !passwords.matches(c.password(),(String)rows.getFirst().get("password_hash")))
            throw fail(401,"INVALID_LOGIN");
        return issue((UUID)rows.getFirst().get("id"),UUID.randomUUID());
    }
    public ResponseEntity<Session> refresh(String raw,boolean logout) {
        var rows=db.list("select * from refresh_tokens where token_hash=? and expires_at>now() for update",hash(raw));
        if(rows.isEmpty()) throw fail(401,"INVALID_REFRESH");
        var row=rows.getFirst();
        UUID family=(UUID)row.get("family_id");
        if(logout || row.get("revoked_at")!=null) {
            // Return normally so reuse detection commits the family revocation.
            db.update("update refresh_tokens set revoked_at=now() where family_id=?",family);
            return ResponseEntity.status(logout?204:401).header("Set-Cookie",cookie("",0).toString()).build();
        }
        db.update("update refresh_tokens set revoked_at=now() where token_hash=?",hash(raw));
        return issue((UUID)row.get("user_id"),family);
    }
    public void revoke(UUID id) {
        db.update("update users set token_version=token_version+1 where id=?",id);
        db.update("update refresh_tokens set revoked_at=now() where user_id=?",id);
    }
    public void forgot(String email) {
        for(var r:db.list("select id from users where email=lower(?) and enabled",email)){
            UUID id=(UUID)r.get("id");
            String token=UUID.randomUUID().toString();
            db.update("insert into resets values(?,?,now()+interval '15 minutes')",hash(token),id);
            db.mail(id,"Password reset","Reset code valid for 15 minutes: "+token,null);
        }
    }
    public void reset(Reset r) {
        UUID id=db.id("delete from resets where token_hash=? and expires_at>now() returning user_id",hash(r.token()));
        replace(id,r.password());
    }
    public void change(Password p) {
        if(!passwords.matches(p.current(),(String)db.one("select password_hash from users where id=? for update",actor()).get("password_hash")))
            throw fail(403,"WRONG_PASSWORD");
        replace(actor(),p.password());
    }
    private void replace(UUID id,String password) {
        db.update("update users set password_hash=? where id=?",passwords.encode(password),id);
        db.update("delete from resets where user_id=?",id);
        revoke(id);
    }
}
