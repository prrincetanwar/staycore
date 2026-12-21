package com.staycore.room;

import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TypeRepository extends JpaRepository<RoomType,UUID> {
    List<RoomType> findByActiveTrueOrderByBasePrice();
}
