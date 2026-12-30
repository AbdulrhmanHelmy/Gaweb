alter table gaweb.accounts add column board_country varchar(2) check(board_country ~ '^[A-Z]{2}$'),
    add column board_grade int check(board_grade between 1 and 12);
alter table gaweb.competition_pool add column subject varchar(60);
update gaweb.competition_pool set subject='MATH' where id in (1,2,3);
alter table gaweb.results add column subjects text[] not null default '{}';

create function gaweb.ranked_subjects() returns trigger language plpgsql as $$
begin
    if new.mode='RANKED' then
        new.subjects := array(
            select distinct p.subject from gaweb.games g
            cross join lateral jsonb_array_elements(g.rounds) question
            join gaweb.competition_pool p on p.payload->>'title'=question->>'title'
                and p.payload->'options'=question->'options'
            where g.code=new.game and p.subject is not null
        );
    end if;
    return new;
end $$;
create trigger snapshot_subjects before insert on gaweb.results
for each row execute function gaweb.ranked_subjects();
