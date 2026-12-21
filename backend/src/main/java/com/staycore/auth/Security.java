package com.staycore.auth;

import com.staycore.common.*;
import static com.staycore.common.Access.*;
import java.util.*;
import org.springframework.http.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.security.interfaces.*;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

@Configuration
@EnableMethodSecurity
public class Security {
    @Bean BCryptPasswordEncoder passwords(){ return new BCryptPasswordEncoder(11); }

    @Bean KeyPair keys(@Value("${app.keys}") String dir,org.springframework.core.env.Environment env) throws Exception {
        if(env.matchesProfiles("test")) {
            var gen=KeyPairGenerator.getInstance("RSA"); gen.initialize(2048); return gen.generateKeyPair();
        }
        var factory=KeyFactory.getInstance("RSA");
        return new KeyPair(factory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(Path.of(dir,"public.der")))),
            factory.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(Path.of(dir,"private.der")))));
    }

    @Bean JwtEncoder encoder(KeyPair keys) {
        var key=new com.nimbusds.jose.jwk.RSAKey.Builder((RSAPublicKey)keys.getPublic())
            .privateKey((RSAPrivateKey)keys.getPrivate()).keyID("staycore").build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
    }
    @Bean JwtDecoder decoder(KeyPair keys) {
        var decoder=NimbusJwtDecoder.withPublicKey((RSAPublicKey)keys.getPublic()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer("staycore"));
        return decoder;
    }
    @Bean SecurityFilterChain chain(HttpSecurity http,Db db,Traffic traffic,ProblemWriter problems) throws Exception {
        // Cookie routes require a custom same-origin header and Strict cookies. No cross-origin CORS grants.
        return http.csrf(c->c.disable()).sessionManagement(c->c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a->a
                .requestMatchers("/actuator/**","/swagger-ui/**","/v3/api-docs/**","/error").permitAll()
                .requestMatchers(HttpMethod.POST,"/api/v1/auth/login","/api/v1/auth/register","/api/v1/auth/refresh",
                    "/api/v1/auth/logout","/api/v1/auth/forgot-password","/api/v1/auth/reset-password",
                    "/api/v1/bookings/quote","/api/v1/payments/webhooks/mock").permitAll()
                .requestMatchers(HttpMethod.GET,"/api/v1/rooms","/api/v1/rooms/*","/api/v1/rooms/*/availability",
                    "/api/v1/room-types","/api/v1/room-types/*","/api/v1/amenities").permitAll()
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN").anyRequest().authenticated())
             .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->problems.write(req,res,401,"UNAUTHORIZED"))
                .accessDeniedHandler((req,res,ex)->problems.write(req,res,403,"FORBIDDEN")))
            .oauth2ResourceServer(o->o.authenticationEntryPoint((req,res,ex)->problems.write(req,res,401,"UNAUTHORIZED")).jwt(j->j.jwtAuthenticationConverter(jwt->{
                var user=UUID.fromString(jwt.getSubject());
                if(db.list("select 1 from users where id=? and enabled and token_version=? and role=?",
                    user,((Number)jwt.getClaim("ver")).longValue(),jwt.getClaimAsString("role")).isEmpty())
                    throw new org.springframework.security.oauth2.server.resource.InvalidBearerTokenException("Revoked");
                return new JwtAuthenticationToken(jwt,List.of(new SimpleGrantedAuthority("ROLE_"+jwt.getClaimAsString("role"))));
            })))
            .addFilterAfter(new org.springframework.web.filter.OncePerRequestFilter(){
                @Override protected void doFilterInternal(jakarta.servlet.http.HttpServletRequest req,
                        jakarta.servlet.http.HttpServletResponse res,jakarta.servlet.FilterChain chain)
                        throws java.io.IOException,jakarta.servlet.ServletException {
                    if(actor()==null||!traffic.isEnabled()||traffic.allow(req,res,"user:"+actor(),true))
                        chain.doFilter(req,res);
                }
            },org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter.class)
            .build();
    }
}
