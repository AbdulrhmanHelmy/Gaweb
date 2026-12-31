package eg.gaweb.accounts;

import jakarta.servlet.http.HttpSession;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/presence")
class Heartbeat {
    private final Presence presence;

    Heartbeat(Presence presence) { this.presence=presence; }

    @PostMapping("/heartbeat")
    void beat(HttpSession session,jakarta.servlet.http.HttpServletResponse response) throws java.io.IOException {
        synchronized(session) {
            long now=System.nanoTime();
            if (session.getAttribute("lastBeat") instanceof Long last && now-last<5_000_000_000L) {
                response.setStatus(429);
                response.setContentType("application/json");
                response.getWriter().write("{\"code\":\"RATE_LIMIT_EXCEEDED\"}");
                return;
            }
            session.setAttribute("lastBeat",now);
        }
    }

    @GetMapping("/summary")
    Presence.Summary summary() { return presence.summary(); }
}
