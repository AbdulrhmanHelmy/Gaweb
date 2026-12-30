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
    SecurityFilterChain security(HttpSecurity http, AccountService accounts) throws Exception {
        return http.addFilterAfter(new SessionCheck(accounts), SecurityContextHolderFilter.class)
            .authorizeHttpRequests(auth -> auth
            .requestMatchers("/actuator/health", "/actuator/health/**", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
            .requestMatchers("/api/auth/csrf", "/api/auth/register", "/api/auth/login",
                "/api/auth/recover", "/api/auth/reset", "/api/auth/verify").permitAll()
            .requestMatchers("/api/**").authenticated()
            .anyRequest().denyAll()).build();
    }
}
