package com.staycore.room;

import org.mapstruct.Mapper;
import org.mapstruct.MappingTarget;
import java.util.UUID;
import java.math.BigDecimal;
import jakarta.validation.constraints.*;

@Mapper(componentModel="spring",unmappedTargetPolicy=org.mapstruct.ReportingPolicy.IGNORE)
public interface TypeMapper {
    record Input(@NotBlank String name,String description,@Positive int capacity,
                 @NotNull @Positive BigDecimal basePrice,long version){}
    record View(UUID id,String name,String description,int capacity,BigDecimal basePrice,long version){}
    View view(RoomType entity);
    @org.mapstruct.Mapping(target="version",ignore=true)
    void copy(Input input,@MappingTarget RoomType entity);
}
