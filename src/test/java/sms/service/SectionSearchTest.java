package sms.service;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import sms.domain.Actor;
import sms.domain.Refusal;
import sms.domain.Role;
import sms.repo.SectionRepo.Listed;

class SectionSearchTest {
    private static final Actor ADMIN = new Actor(1, Role.ADMIN, null);
    private static Listed row(int id, boolean open, int used) {
        return new Listed(id, 8, "CS101", id, "Basic Logic", "Fall", open, 8, used,
                null, id == 2, null, id, "Taylor");
    }
    private final List<Listed> rows = List.of(row(1,true,2),row(2,true,7),
            row(3,true,8),row(4,false,1),row(5,false,8));

    @Test void countsExcludeClosedAndOrderScarceSeatsFirst() {
        var result = SectionSearch.apply(ADMIN, rows, " TaYLoR   Fall CS10 ", "open");
        assertEquals(5,result.total());
        assertEquals(7,result.remaining());
        assertEquals(1,result.full());
        assertEquals(2,result.available());
        assertEquals(List.of(2L,1L),result.rows().stream().map(Listed::id).toList());
        assertEquals(2,SectionSearch.apply(ADMIN,rows,null,"closed").rows().size());
        assertEquals(1,SectionSearch.apply(ADMIN,rows,null,"full").rows().size());
    }

    @Test void roleScopeAndInvalidFilters() {
        assertEquals(2,SectionSearch.apply(new Actor(4,Role.STUDENT,9L),rows,"","mine").rows().getFirst().id());
        assertEquals(3,SectionSearch.apply(new Actor(3,Role.INSTRUCTOR,null),rows,"","mine").rows().getFirst().id());
        for (var invalid : List.of("mine","unknown","")) {
            assertThrows(Refusal.class,()->SectionSearch.apply(ADMIN,rows,"",invalid));
        }
        assertThrows(Refusal.class,()->SectionSearch.apply(ADMIN,rows,"a".repeat(81),"all"));
        assertTrue(SectionSearch.apply(ADMIN,rows,".*",null).rows().isEmpty());
        assertEquals(rows,SectionSearch.apply(ADMIN,rows,null,null).rows());
    }
}
