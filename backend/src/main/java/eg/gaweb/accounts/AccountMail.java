package eg.gaweb.accounts;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.*;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

@Component
class AccountMail {
    private final ObjectProvider<MailSender> sender;
    private final String origin;
    private final String from;

    AccountMail(ObjectProvider<MailSender> sender, @Value("${gaweb.origin:http://localhost:3000}") String origin,
                @Value("${gaweb.from:no-reply@localhost}") String from) {
        this.sender = sender;
        this.origin = origin;
        this.from = from;
    }

    void send(String email, String purpose, String token) {
        var mail = new SimpleMailMessage();
        mail.setTo(email);
        mail.setFrom(from);
        mail.setSubject(switch (purpose) {
            case "reset" -> "جاوب | تغيير كلمة السر • Reset password";
            case "verify" -> "جاوب | أكّد بريدك • Verify email";
            default -> "جاوب | موافقة ولي الأمر • Guardian consent";
        });
        mail.setText("لو ماطلبتش ده، تجاهل الرسالة. الرابط صالح لنص ساعة.\n"
            + "Ignore unsolicited requests. This link expires in 30 minutes.\n"
            + origin + "/account?" + purpose + "=" + token);
        var transport = sender.getIfAvailable();
        if (transport == null) throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        try {
            transport.send(mail);
        } catch (MailException failure) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        }
    }
}
