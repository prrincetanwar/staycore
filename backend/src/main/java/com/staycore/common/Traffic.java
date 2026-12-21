package com.staycore.common;

import com.staycore.common.*;
import java.util.*;
import org.springframework.web.filter.OncePerRequestFilter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.beans.factory.annotation.Value;
import java.io.IOException;

@org.springframework.stereotype.Component
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE+1)
public class Traffic extends OncePerRequestFilter {
    private static final DefaultRedisScript<Long> INCREMENT=new DefaultRedisScript<>("""
        local n=redis.call('incr',KEYS[1])
        if n==1 then redis.call('expire',KEYS[1],ARGV[1]) end
        return n
        """,Long.class);
    private final StringRedisTemplate redis;
    @Value("${app.limits}") boolean enabled;
    public Traffic(StringRedisTemplate redis){this.redis=redis;}
    public boolean isEnabled(){return enabled;}
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
        throws ServletException,IOException {
        String id=UUID.randomUUID().toString();
        res.setHeader("X-Correlation-ID",id);
        try(var scope=org.slf4j.MDC.putCloseable("correlationId",id)){
            long start=System.nanoTime();
            try{
                if(enabled&&req.getRequestURI().startsWith("/api/")&&!allow(req,res,"ip:"+req.getRemoteAddr(),false))return;
                chain.doFilter(req,res);
            }finally{
                org.slf4j.LoggerFactory.getLogger(Traffic.class).atInfo().addKeyValue("method",req.getMethod())
                    .addKeyValue("path",req.getRequestURI()).addKeyValue("status",res.getStatus())
                    .addKeyValue("durationMs",(System.nanoTime()-start)/1000000).log("HTTP");
            }
        }
    }
    public boolean allow(HttpServletRequest req,HttpServletResponse res,String who,boolean user) throws IOException {
        String route=req.getRequestURI();
        String group="general";int cap=user?300:600,ttl=60;
        if(route.endsWith("/login")){group="login";cap=5;}
        else if(route.endsWith("/register")){group="signup";cap=5;ttl=3600;}
        else if(route.endsWith("/forgot-password")){group="reset";cap=3;ttl=3600;}
        else if(route.endsWith("/availability")){group="search";cap=120;}
        else if(user&&req.getMethod().equals("POST")){
            if(route.endsWith("/bookings")||route.endsWith("/on-behalf")){group="booking";cap=10;}
            if(route.endsWith("/payments")){group="payment";cap=10;}
            if(route.endsWith("/invoices")||route.endsWith("/email")){group="invoice";cap=5;}
        }
        int status=429;
        try{
            Long n=redis.execute(INCREMENT,List.of("rate:"+who+":"+group),String.valueOf(ttl));
            if(n!=null&&n<=cap)return true;
        }catch(org.springframework.dao.DataAccessException e){
            if(!route.contains("/auth/"))return true;
            status=503;
        }
        res.setStatus(status);res.setContentType("application/problem+json");res.setHeader("Retry-After",String.valueOf(ttl));
        res.getWriter().write("{\"status\":"+status+",\"errorCode\":\""+(status==429?"RATE_LIMIT":"AUTH_UNAVAILABLE")+"\",\"correlationId\":\""+org.slf4j.MDC.get("correlationId")+"\"}");
        return false;
    }
}
