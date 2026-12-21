package com.staycore.payment;

import java.util.*;
import org.springframework.web.bind.annotation.*;
@RestController
@org.springframework.context.annotation.Profile({"dev","test"})
public class MockController {
    private final Payments payments;
    public MockController(Payments payments){this.payments=payments;}
    @PostMapping("/api/v1/mock-payments/{id}/simulate")
    public Object simulate(@PathVariable UUID id,@RequestParam(defaultValue="true") boolean success){
        return payments.simulate(id,success);
    }
}
