package com.staycore.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;

public record Policy(int fullHours,int halfHours) {
    public Policy {
        if(halfHours<0 || fullHours<halfHours)throw new IllegalArgumentException("Refund windows");
    }
    public BigDecimal refund(BigDecimal paid,Instant now,Instant arrival) {
        long hours=Duration.between(now,arrival).toHours();
        return hours>=fullHours?paid:hours>=halfHours?paid.divide(BigDecimal.valueOf(2),2,RoundingMode.HALF_UP):BigDecimal.ZERO;
    }
    public static boolean allowed(String from,String to) {
        return switch(from){
            case "PENDING" -> to.equals("CONFIRMED")||to.equals("CANCELLED");
            case "CONFIRMED" -> to.equals("CHECKED_IN")||to.equals("CANCELLED");
            case "CHECKED_IN" -> to.equals("CHECKED_OUT");
            default -> false;
        };
    }
}
