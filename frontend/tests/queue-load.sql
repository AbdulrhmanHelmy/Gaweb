\set ON_ERROR_STOP on
-- Standalone psql journey for an empty migrated disposable database with ten competition fixtures.
do $$
begin
    if current_database()<>'gaweb_recovery' or (select count(*) from gaweb.competition_pool)<>10
       or exists (select from gaweb.accounts where name like 'LoadTicket%') then
        raise exception 'Use the fresh gaweb_recovery fixture database only';
    end if;
end $$;

create temp table tickets (n int primary key, code uuid, account bigint);
create function pg_temp.enqueue(n int, rating int) returns void language plpgsql as $$
declare actor bigint;
declare room uuid := gen_random_uuid();
begin
    insert into gaweb.accounts(email,name,password_hash,minor,verified)
      values(gen_random_uuid()::text||'@example.invalid','LoadTicket'||n,'disabled',false,true) returning id into actor;
    insert into gaweb.games(code,host,mode,rounds,seconds,queued_at,entry_rating,expires)
      select room,actor,'RANKED',jsonb_agg(payload),20,clock_timestamp(),rating,now()+interval '3 minutes'
      from gaweb.competition_pool;
    insert into gaweb.players(game,player) values(room,actor);
    insert into tickets values(n,room,actor);
end $$;

do $$
begin
    for i in 1..26 loop
        perform pg_temp.enqueue(i,14000+i*600);
    end loop;
    commit;
    for wave in 0..4 loop
        for band in 0..4 loop
            -- Disjoint bands with a 200-point gap. Only the widening worker can pair these.
            perform pg_temp.enqueue(27+wave*10+band*2,1500+wave*2200+band*400);
            perform pg_temp.enqueue(28+wave*10+band*2,1700+wave*2200+band*400);
        end loop;
        commit;
        perform pg_sleep(10);
    end loop;
    for poll in 1..40 loop
        exit when (select count(*) from tickets join gaweb.games using(code) where starts is not null)=25;
        perform pg_sleep(1);
    end loop;
end $$;

select count(*) as matches, min(starts-queued_at-interval '3 seconds') as shortest,
 max(starts-queued_at-interval '3 seconds') as longest from tickets join gaweb.games using(code) where starts is not null;
do $$
begin
    if (select count(*) from tickets join gaweb.games using(code)
         where n<=26 and starts is null and not cancelled and expires>clock_timestamp())<>26
       or (select count(*) from tickets h join tickets t on t.n=h.n+1
           join gaweb.games g on g.code=h.code join gaweb.games old on old.code=t.code
           where h.n>=27 and h.n%2=1 and old.paired_code=h.code and old.cancelled
             and g.starts-g.queued_at between interval '33 seconds' and interval '45 seconds'
             and (select count(*) from gaweb.players where game=h.code and ready and player in (h.account,t.account))=2)<>25
       or (select count(distinct p.player) from tickets join gaweb.games using(code)
           join gaweb.players p on p.game=code where starts is not null)<>50 then
        raise exception 'Missed, early, late, or duplicate match';
    end if;
end $$;
