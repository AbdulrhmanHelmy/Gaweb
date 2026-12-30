package eg.gaweb.accounts;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public final class SessionCheck extends OncePerRequestFilter {
    private final AccountService accounts;

    public SessionCheck(AccountService accounts) {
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
            response.sendError(403);
            return;
        }
        chain.doFilter(request, response);
    }
}
