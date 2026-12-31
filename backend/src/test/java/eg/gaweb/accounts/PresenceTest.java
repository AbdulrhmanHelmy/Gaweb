package eg.gaweb.accounts;

import java.time.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import static org.junit.jupiter.api.Assertions.*;

class PresenceTest {
    @Test void sessionsAndExpiry() {
        var clock=new Clock() {
            Instant current=Instant.EPOCH;
            public ZoneId getZone() { return ZoneOffset.UTC; }
            public Clock withZone(ZoneId zone) { return this; }
            public Instant instant() { return current; }
        };
        var presence=new Presence(null,clock,3);
        assertTrue(presence.online().isEmpty());
        var first=new MockHttpSession();
        var second=new MockHttpSession();
        presence.activity(first,1,0,"STUDENT");
        assertEquals(1,presence.online().size());
        presence.activity(second,1,0,"STUDENT");
        IntStream.range(0,100).parallel().forEach(i->presence.activity(first,1,0,"STUDENT"));
        assertEquals(1,presence.online().size());
        first.invalidate();
        assertEquals(1,presence.online().size());
        second.invalidate();
        assertTrue(presence.online().isEmpty());
        IntStream.range(0,100).parallel().forEach(i->presence.touch("s"+i,i,0,"STUDENT"));
        assertEquals(3,presence.online().size());
        clock.current=Instant.EPOCH.plusSeconds(90);
        assertTrue(presence.online().isEmpty());
    }
}
