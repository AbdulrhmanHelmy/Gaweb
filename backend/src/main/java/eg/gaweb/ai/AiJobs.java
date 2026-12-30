package eg.gaweb.ai;

import jakarta.annotation.PreDestroy;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/ai")
class AiJobs {
    private final JobService jobs;

    AiJobs(JobService jobs) { this.jobs = jobs; }

    @PostMapping
    long start(@Valid @ModelAttribute Generation generation, Principal actor) throws Exception {
        return jobs.start(Long.parseLong(actor.getName()),generation);
    }

    @GetMapping
    List<Map<String,Object>> list(Principal actor) {
        return jobs.list(Long.parseLong(actor.getName()));
    }

    @DeleteMapping("/{id}")
    void cancel(@PathVariable long id, Principal actor) {
        jobs.cancel(id,Long.parseLong(actor.getName()));
    }
}

@Service
class JobService {
    private final Provider provider;
    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1,1,15,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(8),Thread.ofPlatform().daemon().factory());

    JobService(Provider provider, JdbcTemplate db, TransactionTemplate transaction) {
        this.provider = provider;
        this.db = db;
        this.transaction = transaction;
        worker.allowCoreThreadTimeOut(true);
    }

    @EventListener(ContextRefreshedEvent.class)
    void recover() {
        db.update("update gaweb.ai_jobs set status='FAILED' where status in ('QUEUED','RUNNING')");
    }

    @PreDestroy
    void stop() { worker.shutdownNow(); }

    private long reserve(long owner, String task) {
        db.queryForObject("select id from gaweb.accounts where id=? for update",Long.class,owner);
        int daily = db.queryForObject("""
            select count(*) from gaweb.ai_jobs where owner_id=? and created>now()-interval '24 hours'
            """, Integer.class,owner);
        if (daily>=db.queryForObject("select daily from gaweb.ai_policy",Integer.class))
            throw new ResponseStatusException(TOO_MANY_REQUESTS);
        return db.queryForObject("insert into gaweb.ai_jobs(owner_id,task) values (?,?) returning id",
            Long.class,owner,task);
    }

    long start(long owner, Generation spec) throws Exception {
        if (!provider.configured()) throw new ResponseStatusException(SERVICE_UNAVAILABLE);
        var input = spec.input();
        long id = transaction.execute(tx -> reserve(owner,spec.task()));
        try {
            worker.execute(() -> run(id,spec,input));
        } catch (RejectedExecutionException failure) {
            db.update("delete from gaweb.ai_jobs where id=?",id);
            throw new ResponseStatusException(TOO_MANY_REQUESTS);
        }
        return id;
    }

    private void run(long id, Generation spec, List<Map<String,Object>> input) {
        if (db.update("update gaweb.ai_jobs set status='RUNNING' where id=? and status='QUEUED'",id)==0) return;
        int tokens = 0;
        try {
            var response = provider.complete(spec.instructions(),input);
            tokens = response.tokens();
            var result = spec.validate(response.content());
            db.update("""
                update gaweb.ai_jobs set result=case when status='RUNNING' then ?::jsonb end,
                status=case when status='RUNNING' then 'DONE' else status end,tokens=? where id=?
                """,result,tokens,id);
        } catch (Exception failed) {
            db.update("""
                update gaweb.ai_jobs set tokens=?,status=case when status='RUNNING' then 'FAILED' else status end where id=?
                """,tokens,id);
            if (failed instanceof InterruptedException) Thread.currentThread().interrupt();
        }
    }

    List<Map<String,Object>> list(long owner) {
        return db.query("""
            select id,status,task,tokens,result::text from gaweb.ai_jobs where owner_id=? order by id desc limit 20
            """, (rs,row) -> {
                Map<String,Object> item = new HashMap<>();
                item.put("id",rs.getLong(1));
                item.put("status",rs.getString(2));
                item.put("task",rs.getString(3));
                item.put("tokens",rs.getInt(4));
                if (rs.getString(5)!=null) item.put("result",Generation.JSON.readTree(rs.getString(5)));
                return item;
            },owner);
    }

    void cancel(long id, long owner) {
        if (db.update("""
            update gaweb.ai_jobs set status='CANCELLED' where id=? and owner_id=? and status in ('QUEUED','RUNNING')
            """,id,owner)==0) throw new ResponseStatusException(NOT_FOUND);
    }
}
