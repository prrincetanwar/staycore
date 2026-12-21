package com.staycore.common;

import java.util.*;
import org.springframework.http.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;

public final class Access {
    private Access() {}
    private static Jwt token() {
        var a=SecurityContextHolder.getContext().getAuthentication();
        return a!=null && a.getPrincipal() instanceof Jwt jwt ? jwt : null;
    }
    public static UUID actor() { return token()==null ? null : UUID.fromString(token().getSubject()); }
    public static boolean staff() {
        return token()!=null && Set.of("ADMIN","RECEPTIONIST").contains(token().getClaimAsString("role"));
    }
    public static void own(Object guest) {
        if (!staff() && !Objects.equals(actor(),guest)) throw fail(404,"NOT_FOUND");
    }
    public static ResponseStatusException fail(int status,String code) {
        return new ResponseStatusException(HttpStatus.valueOf(status),code);
    }
    public static void require(boolean condition,String code) {
        if(!condition) throw fail(409,code);
    }
    public static int limit(int size) { return Math.clamp(size,1,100); }
    public static long offset(int page,int size) { return (long)Math.max(0,page)*limit(size); }

    public static String hash(String value) {
        try {
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch(java.security.NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }
}
