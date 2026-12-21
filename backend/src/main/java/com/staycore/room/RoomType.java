package com.staycore.room;

import jakarta.persistence.*;
import java.util.UUID;
import java.math.BigDecimal;

@Entity
@Table(name="room_types")
public class RoomType {
    @Id @GeneratedValue(strategy=GenerationType.UUID) public UUID id;
    @Column(length=80) public String name;
    public String description;
    public int capacity;
    public BigDecimal basePrice;
    public boolean active=true;
    @Version public long version;
}
