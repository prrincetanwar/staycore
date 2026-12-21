package com.staycore.room;

import java.util.*;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.*;

@RestController
@RequestMapping("/api/v1")
public class RoomController {
    private final Inventory service;
    public RoomController(Inventory service){this.service=service;}

    @GetMapping("/room-types")
    public Object types(){
        return service.types();
    }

    @GetMapping("/room-types/{id}")
    public Object type(@PathVariable UUID id){
        return service.get(id);
    }

    @PostMapping("/room-types") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createType(@Valid @RequestBody TypeMapper.Input body){
        return service.save(null,body);
    }

    @PatchMapping("/room-types/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object changeType(@PathVariable UUID id, @Valid @RequestBody TypeMapper.Input body){
        return service.save(id,body);
    }

    @DeleteMapping("/room-types/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object archive(@PathVariable UUID id){
        return service.save(id,null);
    }

    @GetMapping("/rooms")
    public Object list(@RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="20") int size){
        return service.catalog(null,page,size);
    }

    @GetMapping("/rooms/{id}")
    public Object get(@PathVariable UUID id){
        return service.catalog(id,0,1);
    }

    @GetMapping("/rooms/availability")
    public Object find(@Valid @ModelAttribute Inventory.Search search){
        return service.search(search,null);
    }

    @GetMapping("/rooms/{id}/availability")
    public Object findRoom(@Valid @ModelAttribute Inventory.Search search, @PathVariable UUID id){
        return service.search(search,id);
    }

    @PostMapping("/rooms") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createRoom(@Valid @RequestBody Inventory.Room body){
        return service.room(null,body);
    }

    @PatchMapping("/rooms/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object room(@PathVariable UUID id, @Valid @RequestBody Inventory.Room body){
        return service.room(id,body);
    }

    @DeleteMapping("/rooms/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object deactivate(@PathVariable UUID id){
        return service.status(id,"INACTIVE",false);
    }

    @PatchMapping("/rooms/{id}/status") @PreAuthorize("hasRole('ADMIN')")
    public Object status(@PathVariable UUID id, @RequestParam String status){
        return service.status(id,status,false);
    }

    @PatchMapping("/rooms/{id}/housekeeping") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object clean(@PathVariable UUID id, @RequestParam String status){
        return service.status(id,status,true);
    }

    @GetMapping("/rooms/{id}/calendar") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object calendar(@PathVariable UUID id){
        return service.calendar(id,false);
    }

    @PostMapping("/rooms/{id}/images") @PreAuthorize("hasRole('ADMIN')")
    public Object addImage(@PathVariable UUID id, @Valid @RequestBody Inventory.Image body){
        return service.image(id,null,body);
    }

    @DeleteMapping("/rooms/{id}/images/{imageId}") @PreAuthorize("hasRole('ADMIN')")
    public Object removeImage(@PathVariable UUID id, @PathVariable UUID imageId){
        return service.image(id,imageId,null);
    }

    @PutMapping("/rooms/{id}/amenities") @PreAuthorize("hasRole('ADMIN')")
    public Object assign(@PathVariable UUID id, @Valid @RequestBody List<UUID> body){
        return service.assign(id,body);
    }

    @GetMapping("/amenities")
    public Object amenities(){
        return service.amenities();
    }

    @PostMapping("/amenities") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createAmenity(@Valid @RequestBody Inventory.Amenity body){
        return service.amenity(null,body);
    }

    @PatchMapping("/amenities/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object updateAmenity(@PathVariable UUID id, @Valid @RequestBody Inventory.Amenity body){
        return service.amenity(id,body);
    }

    @DeleteMapping("/amenities/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object removeAmenity(@PathVariable UUID id){
        return service.amenity(id,null);
    }

    @PostMapping("/rooms/{id}/maintenance") @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    public Object createBlock(@PathVariable UUID id, @Valid @RequestBody Inventory.Block body){
        return service.block(id,null,body);
    }

    @GetMapping("/rooms/{id}/maintenance") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object blocks(@PathVariable UUID id){
        return service.calendar(id,true);
    }

    @GetMapping("/maintenance") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public Object all(){
        return service.calendar(null,true);
    }

    @PatchMapping("/maintenance/{id}") @PreAuthorize("hasRole('ADMIN')")
    public Object editBlock(@PathVariable UUID id, @Valid @RequestBody Inventory.Block body){
        return service.block(null,id,body);
    }

    @PostMapping("/maintenance/{id}/complete") @PreAuthorize("hasAnyRole('ADMIN','RECEPTIONIST')")
    public void complete(@PathVariable UUID id){
        service.finish(id,"COMPLETE");
    }

    @PostMapping("/maintenance/{id}/cancel") @PreAuthorize("hasRole('ADMIN')")
    public void cancel(@PathVariable UUID id){
        service.finish(id,"CANCEL");
    }
}
