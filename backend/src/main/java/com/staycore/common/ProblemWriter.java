package com.staycore.common;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.*;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;

@Component
public class ProblemWriter {
    private final ObjectMapper json;
    public ProblemWriter(ObjectMapper json){this.json=json;}
    public void write(HttpServletRequest req,HttpServletResponse res,int status,String code) throws IOException {
        res.setStatus(status);
        res.setContentType("application/problem+json");
        if(status==401)res.setHeader("WWW-Authenticate","Bearer");
        json.writeValue(res.getOutputStream(),Map.of("status",status,"detail",code,"errorCode",code,
            "correlationId",String.valueOf(MDC.get("correlationId")),"instance",req.getRequestURI(),"timestamp",Instant.now()));
    }
}
