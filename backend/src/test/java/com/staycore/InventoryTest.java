package com.staycore;

import com.staycore.room.*;
import com.staycore.common.*;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import java.time.LocalDate;
import org.springframework.web.server.ResponseStatusException;

class InventoryTest {
    @Test void rejectZeroNightSearchBeforeCache(){
        var db=mock(Db.class);
        var cache=mock(Cache.class);
        var service=new Inventory(db,cache,mock(TypeRepository.class),mock(TypeMapper.class),"Asia/Kolkata");
        var day=LocalDate.now().plusDays(2);
        assertThrows(ResponseStatusException.class,()->service.search(new Inventory.Search(day,day,2,null,null,null,null,0,20,null),null));
        verifyNoInteractions(db,cache);
    }
    @Test void controllersDoNotAccessRepositories(){
        var classes=new com.tngtech.archunit.core.importer.ClassFileImporter().importPackages("com.staycore");
        com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses().that().haveSimpleNameEndingWith("Controller")
            .should().dependOnClassesThat().areAnnotatedWith(org.springframework.stereotype.Repository.class).check(classes);
    }
}
