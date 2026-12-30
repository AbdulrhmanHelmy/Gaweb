package eg.gaweb.accounts;

import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.util.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import static eg.gaweb.accounts.AccountService.*;

@RestController
@RequestMapping("/api/auth")
class Accounts {
    private final AccountService service;

    Accounts(AccountService service) {
        this.service = service;
    }

    record Address(@NotBlank @Email @Size(max=254) String email) {}
    record Link(@NotNull @Pattern(regexp="[a-f0-9]{64}") String token) {}
    record Reset(@NotNull @Pattern(regexp="[a-f0-9]{64}") String token, @NotBlank @Size(min=12,max=64) String password) {}
    record Confirmation(@NotBlank @Size(max=64) String password) {}

    @GetMapping("/csrf")
    Map<String,String> csrf(CsrfToken csrf) {
        return Map.of("token", csrf.getToken());
    }

    @PostMapping("/register")
    void register(@Valid @RequestBody Registration registration, HttpServletRequest request) {
        service.limit("register:" + request.getRemoteAddr(), 12);
        service.register(registration);
    }

    @PostMapping("/recover")
    void recover(@Valid @RequestBody Address address, HttpServletRequest request) {
        String email = address.email.toLowerCase(Locale.ROOT);
        service.limit("recover:" + request.getRemoteAddr(), 12);
        service.limit("email:" + email, 3);
        service.recover(email);
    }

    @PostMapping("/reset")
    void reset(@Valid @RequestBody Reset reset, HttpSession session) {
        service.reset(reset.token, reset.password);
        session.invalidate();
    }

    @PostMapping("/verify")
    void verify(@Valid @RequestBody Link link) {
        service.verify(link.token);
    }

    @PostMapping("/consent")
    void consent(@Valid @RequestBody Link link, Principal actor) {
        service.consent(link.token, Long.parseLong(actor.getName()));
    }

    @PostMapping("/login")
    Account login(@Valid @RequestBody Login login, HttpServletRequest request, HttpServletResponse response) {
        service.limit("login:" + request.getRemoteAddr(), 50);
        service.limit("account:" + login.email().toLowerCase(Locale.ROOT), 10);
        var session = service.login(login);
        var account = session.account();
        var auth = UsernamePasswordAuthenticationToken.authenticated(Long.toString(account.id()), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + account.role())));
        auth.setDetails(session.version());
        request.getSession().invalidate();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
        return account;
    }

    @PostMapping("/logout")
    void logout(HttpSession session) {
        session.invalidate();
        SecurityContextHolder.clearContext();
    }

    @GetMapping("/me")
    Account me(Principal actor) {
        return service.account(Long.parseLong(actor.getName()));
    }

    @PutMapping("/me")
    Account update(@Valid @RequestBody Profile profile, Principal actor) {
        return service.update(Long.parseLong(actor.getName()), profile);
    }

    @DeleteMapping("/me")
    void delete(@Valid @RequestBody Confirmation confirmation, Principal actor, HttpSession session) {
        service.delete(Long.parseLong(actor.getName()), confirmation.password);
        logout(session);
    }
}
