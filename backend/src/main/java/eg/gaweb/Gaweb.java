package eg.gaweb;

import eg.gaweb.accounts.AccountService;
import eg.gaweb.accounts.SessionCheck;
import org.springframework.security.web.context.SecurityContextHolderFilter;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@SpringBootApplication
public class Gaweb {
    public static void main(String[] args) {
        SpringApplication.run(Gaweb.class, args);
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, AccountService accounts, eg.gaweb.accounts.Presence presence) throws Exception {
        return http.addFilterAfter(new SessionCheck(accounts,presence), SecurityContextHolderFilter.class)
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint((req,res,error)->{
                    res.setStatus(req.getRequestURI().startsWith("/api/")?401:403);
                    res.setContentType("application/json");
                    res.getWriter().write("{\"code\":\"AUTHENTICATION_REQUIRED\"}");
                })
                .accessDeniedHandler((req,res,error)->{
                    res.setStatus(403);
                    res.setContentType("application/json");
                    res.getWriter().write("{\"code\":\"ACCESS_DENIED\"}");
                }))
            .authorizeHttpRequests(auth -> auth
            .requestMatchers("/actuator/health", "/actuator/health/**", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
            .requestMatchers("/api/auth/csrf", "/api/auth/register", "/api/auth/login",
                "/api/auth/recover", "/api/auth/reset", "/api/auth/verify").permitAll()
            .requestMatchers("/api/**").authenticated()
            .anyRequest().denyAll()).build();
    }
}
