package com.staycore;

import com.staycore.booking.Policy;
import java.math.BigDecimal;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class PolicyTest {
    @Test void boundaries(){
        var p=new Policy(48,24);
        var amount=new BigDecimal("99.99");
        Instant now=Instant.EPOCH;
        assertEquals(amount,p.refund(amount,now,now.plusSeconds(48*3600)));
        assertEquals(new BigDecimal("50.00"),p.refund(amount,now,now.plusSeconds(24*3600)));
        assertEquals(BigDecimal.ZERO,p.refund(amount,now,now.plusSeconds(24*3600-1)));
    }
    @Test void terminalStates(){
        assertFalse(Policy.allowed("CANCELLED","CONFIRMED"));
        assertFalse(Policy.allowed("CHECKED_OUT","CHECKED_IN"));
        assertFalse(Policy.allowed("PENDING","CHECKED_IN"));
        assertTrue(Policy.allowed("CONFIRMED","CHECKED_IN"));
    }
}
