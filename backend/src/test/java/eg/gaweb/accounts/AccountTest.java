package eg.gaweb.accounts;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static eg.gaweb.accounts.AccountService.*;

@SpringBootTest
@Transactional
class AccountTest {
    @Autowired AccountService accounts;
    @Autowired JdbcTemplate db;
    @MockitoBean AccountMail mail;

    private String token(String purpose) {
        var value = ArgumentCaptor.forClass(String.class);
        verify(mail).send(eq("test@example.invalid"),eq(purpose),value.capture());
        return value.getValue();
    }

    @Test
    void verificationRecoveryAndRevocation() {
        String email = "test@example.invalid";
        String password = java.util.UUID.randomUUID().toString();
        accounts.register(new Registration(email,password,"Student",false,null));
        var credentials = new Login(email,password);
        assertThrows(ResponseStatusException.class, () -> accounts.login(credentials));
        String verify = token("verify");
        accounts.verify(verify);
        var session = accounts.login(credentials);
        assertEquals("STUDENT",session.account().role());
        assertFalse(session.account().publicProfile());
        accounts.recover(email);
        String reset = token("reset");
        accounts.reset(reset,java.util.UUID.randomUUID().toString());
        assertFalse(accounts.valid(session.account().id(),session.version(),"STUDENT"));
        assertThrows(ResponseStatusException.class, () -> accounts.reset(reset,password));
    }

    @Test
    void expiredLinksFail() {
        String email = "test@example.invalid";
        accounts.register(new Registration(email,java.util.UUID.randomUUID().toString(),"Student",false,null));
        accounts.recover(email);
        String reset = token("reset");
        db.update("update gaweb.account_links set expires=now() where recipient=?",email);
        assertThrows(ResponseStatusException.class, () -> accounts.reset(reset,java.util.UUID.randomUUID().toString()));
    }
}
