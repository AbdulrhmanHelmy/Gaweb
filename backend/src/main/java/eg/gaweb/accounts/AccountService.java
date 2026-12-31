package eg.gaweb.accounts;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class AccountService {
    private final JdbcTemplate db;
    private final AccountMail mail;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(11);
    private final String dummy = encoder.encode(UUID.randomUUID().toString());

    AccountService(JdbcTemplate db, AccountMail mail) {
        this.db = db;
        this.mail = mail;
    }

    record Registration(@Email @NotBlank @Size(max=254) String email,
                        @NotBlank @Size(min=12,max=64) String password,
                        @NotBlank @Size(max=60) String name,
                        @NotNull Boolean minor,
                        @Email @Size(max=254) String guardianEmail) {}
    record Login(@Email @NotBlank @Size(max=254) String email, @NotBlank @Size(max=64) String password) {}
    record Profile(@NotBlank @Size(max=60) String name, @NotBlank @Size(max=16) String avatar,
                   @NotNull Boolean publicProfile) {}
    record Account(long id, String name, String email, String role, String avatar,
                   boolean publicProfile, boolean minor, boolean verified, Long guardianId) {}
    record Session(Account account, long version) {}

    private String hash(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) throw new ResponseStatusException(BAD_REQUEST);
        return encoder.encode(password);
    }

    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    void limit(String key, int max) {
        db.update("delete from gaweb.auth_limits where expires <= now()");
        Integer attempts = db.queryForObject("""
            insert into gaweb.auth_limits values (?,1,now()+interval '10 minutes')
            on conflict(bucket) do update set attempts=gaweb.auth_limits.attempts+1 returning attempts
            """, Integer.class, digest(key));
        if (attempts > max) throw new ResponseStatusException(TOO_MANY_REQUESTS);
    }

    @Transactional
    public void register(Registration input) {
        String email = input.email.toLowerCase(Locale.ROOT);
        if (input.minor && (input.guardianEmail == null || input.guardianEmail.isBlank()
                || input.guardianEmail.equalsIgnoreCase(email))) throw new ResponseStatusException(BAD_REQUEST);
        var ids = db.queryForList("""
            insert into gaweb.accounts(email,password_hash,name,minor) values (?,?,?,?)
            on conflict(email) do nothing returning id
            """, Long.class, email, hash(input.password), input.name.strip(), input.minor);
        if (ids.isEmpty()) return;
        issue(ids.getFirst(), email, "verify");
        if (input.minor) issue(ids.getFirst(), input.guardianEmail.toLowerCase(Locale.ROOT), "consent");
    }

    private void issue(long id, String email, String purpose) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        db.update("""
            insert into gaweb.account_links values (?,?,?,?,now()+interval '30 minutes')
            on conflict(account_id,purpose) do update set digest=excluded.digest, expires=excluded.expires
            """, id, purpose, digest(token), email);
        mail.send(email, purpose, token);
    }

    @Transactional
    public void recover(String email) {
        db.queryForList("select id from gaweb.accounts where email=? for update", Long.class, email)
            .forEach(id -> issue(id, email, "reset"));
    }

    private long consume(String token, String purpose, Long guardian) {
        var ids = db.queryForList("""
            delete from gaweb.account_links where digest=? and purpose=? and expires>now()
            and (purpose <> 'consent' or recipient in
                (select email from gaweb.accounts where id=? and verified and role='PARENT'))
            returning account_id
            """, Long.class, digest(token), purpose, guardian);
        if (ids.isEmpty()) throw new ResponseStatusException(BAD_REQUEST);
        return ids.getFirst();
    }

    @Transactional
    public void verify(String token) {
        db.update("update gaweb.accounts set verified=true where id=?", consume(token, "verify", null));
    }

    @Transactional
    public void consent(String token, long guardian) {
        var eligible=db.queryForList("""
            select id from gaweb.accounts where id=? and role='PARENT' and verified and not suspended and not minor
            for update
            """,Long.class,guardian);
        if (eligible.isEmpty()) throw new ResponseStatusException(FORBIDDEN);
        long child=consume(token,"consent",guardian);
        if (db.update("""
            update gaweb.accounts set guardian_id=?,session_version=session_version+1
            where id=? and minor and guardian_id is null
            """,guardian,child)!=1) throw new ResponseStatusException(CONFLICT);
    }

    @Transactional
    public void reset(String token, String password) {
        db.update("update gaweb.accounts set password_hash=?,session_version=session_version+1 where id=?",
            hash(password), consume(token,"reset",null));
    }

    Account account(long id) {
        return db.queryForObject("""
            select id,name,email,role,avatar,public_profile,minor,verified,guardian_id from gaweb.accounts where id=?
            """, (rs, row) -> new Account(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
            rs.getString(5), rs.getBoolean(6), rs.getBoolean(7), rs.getBoolean(8), rs.getObject(9,Long.class)), id);
    }

    @Transactional
    public Session login(Login input) {
        var rows = db.queryForList("select id,password_hash,session_version from gaweb.accounts where email=? and not suspended",
            input.email.toLowerCase(Locale.ROOT));
        String stored = rows.isEmpty() ? dummy : (String) rows.getFirst().get("password_hash");
        if (input.password.getBytes(StandardCharsets.UTF_8).length > 72 || !encoder.matches(input.password,stored)
                || rows.isEmpty()) throw new ResponseStatusException(UNAUTHORIZED);
        var row = rows.getFirst();
        var user = account((Long) row.get("id"));
        if (!user.verified || (user.minor && !valid(user.id,(Long)row.get("session_version"),user.role))) throw new ResponseStatusException(FORBIDDEN);
        return new Session(user,(Long) row.get("session_version"));
    }

    boolean valid(long id, long version, String role) {
        return Boolean.TRUE.equals(db.queryForObject("""
            select exists(select from gaweb.accounts where id=? and session_version=? and role=?
                and verified and not suspended and (not minor or exists(select from gaweb.accounts p where p.id=gaweb.accounts.guardian_id
                    and p.verified and not p.suspended and p.role='PARENT')))
            """, Boolean.class,id,version,role));
    }

    @Transactional
    public Account update(long id, Profile profile) {
        db.update("update gaweb.accounts set name=?,avatar=?,public_profile=(? and not minor) where id=?",
            profile.name.strip(), profile.avatar, profile.publicProfile,id);
        return account(id);
    }

    @Transactional
    public void delete(long id, String password) {
        String stored = db.queryForObject("select password_hash from gaweb.accounts where id=? for update",String.class,id);
        if (!encoder.matches(password,stored)) throw new ResponseStatusException(FORBIDDEN);
        db.update("delete from gaweb.accounts where id=?",id);
    }
}
