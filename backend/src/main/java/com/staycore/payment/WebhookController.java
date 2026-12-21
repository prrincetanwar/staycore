package com.staycore.payment;

import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@RequestMapping("/api/v1/payments/webhooks")
public class WebhookController {
    private final Payments payments;
    public WebhookController(Payments payments){this.payments=payments;}
    @PostMapping("/mock")
    public Object receive(@RequestBody byte[] raw,@RequestHeader("X-Signature") String signature){
        return payments.webhook(raw,signature);
    }
}
