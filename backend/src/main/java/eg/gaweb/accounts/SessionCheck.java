package eg.gaweb.accounts;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public final class SessionCheck extends OncePerRequestFilter {
    private final AccountService accounts;

    private final Presence presence;

    public SessionCheck(AccountService accounts, Presence presence) {
        this.presence=presence;
        this.accounts = accounts;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getDetails() instanceof Long version &&
            !accounts.valid(Long.parseLong(auth.getName()), version,
                auth.getAuthorities().iterator().next().getAuthority().substring(5))) {
            SecurityContextHolder.clearContext();
            var session = request.getSession(false);
            if (session != null) session.invalidate();
            response.setStatus(403);
            response.setContentType("application/json");
            response.getWriter().write("{\"code\":\"ACCESS_DENIED\"}");
            return;
        }
        var session=request.getSession(false);
        String path=request.getRequestURI();
        chain.doFilter(request, response);
        if (session!=null && auth!=null && auth.getDetails() instanceof Long version &&
                response.getStatus()<400 && path.matches("/api/(dashboard|presence/heartbeat|games/.*|topics.*|curriculum/.*|questions/.*|learning.*)") &&
                !String.valueOf(request.getHeader("User-Agent")).matches("(?i).*(bot|spider|crawler|monitor|probe).*")) {
            try {
                presence.activity(session,Long.parseLong(auth.getName()),version,
                    auth.getAuthorities().iterator().next().getAuthority().substring(5));
            } catch (IllegalStateException invalidated) {
                // Concurrent logout has already unbound this session.
            }
        }
    }
}
