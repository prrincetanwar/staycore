package com.staycore.booking;

import static com.staycore.common.Access.*;
import java.util.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.*;
import com.staycore.pricing.Quotes.Request;
@RestController
@RequestMapping("/api/v1")
public class BookingController {
    private final Reservations service;
    public BookingController(Reservations service){this.service=service;}

    @PostMapping("/bookings/quote")
    public Object quote(@Valid @RequestBody Request body){
        return service.quote(body);
    }

    @PostMapping("/coupons/validate")
    public Object validate(@Valid @RequestBody Request body){
        return service.quote(body);
    }

    @PostMapping("/bookings") @ResponseStatus(HttpStatus.CREATED)
    public Object createBooking(@Valid @RequestBody Request body, @RequestHeader("Idempotency-Key") String key){
        return service.create(body,key,actor());
    }

    @PostMapping("/bookings/on-behalf") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')") @ResponseStatus(HttpStatus.CREATED)
    public Object createForGuest(@Valid @RequestBody Request body, @RequestHeader("Idempotency-Key") String key, @RequestParam UUID guestId){
        return service.create(body,key,guestId);
    }

    @GetMapping("/bookings/me")
    public Object mine(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size){
        return service.list(actor(),"",page,size);
    }

    @GetMapping("/bookings") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object all(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size){
        return service.list(null,"",page,size);
    }

    @GetMapping("/bookings/arrivals") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object arrivals(@RequestParam(defaultValue="0") int page){
        return service.list(null,"arrival",page,50);
    }

    @GetMapping("/bookings/departures") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object departures(@RequestParam(defaultValue="0") int page){
        return service.list(null,"departure",page,50);
    }

    @GetMapping("/bookings/{id}")
    public Object read(@PathVariable UUID id){
        return service.get(id);
    }

    @GetMapping("/bookings/reference/{reference}") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object lookup(@PathVariable String reference){
        return service.reference(reference);
    }

    @GetMapping("/bookings/{id}/history")
    public Object history(@PathVariable UUID id){
        return service.history(id);
    }

    @GetMapping("/bookings/{id}/hold")
    public Object hold(@PathVariable UUID id){
        return service.get(id);
    }

    @GetMapping("/bookings/{id}/cancellation-preview")
    public Object preview(@PathVariable UUID id){
        return service.preview(id);
    }

    @PostMapping("/bookings/{id}/cancel")
    public Object cancel(@PathVariable UUID id, @RequestParam(defaultValue="Cancelled") String reason, @RequestParam(defaultValue="false") boolean hotel, @RequestHeader("Idempotency-Key") String key){
        return service.cancel(id,reason,hotel,key);
    }

    @PostMapping("/bookings/{id}/check-in") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object checkIn(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key){
        return service.move(id,true,key);
    }

    @PostMapping("/bookings/{id}/check-out") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object checkOut(@PathVariable UUID id, @RequestHeader("Idempotency-Key") String key){
        return service.move(id,false,key);
    }
}
