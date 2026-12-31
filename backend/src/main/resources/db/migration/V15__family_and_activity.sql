alter table gaweb.accounts
    add column time_zone varchar(80) not null default 'Africa/Cairo',
    add column multiplayer_allowed boolean not null default false,
    add column groups_allowed boolean not null default false,
    add constraint distinct_guardian check(guardian_id is null or (minor and guardian_id<>id));

create index children_by_guardian on gaweb.accounts(guardian_id) where guardian_id is not null;

update gaweb.content set published=false, visibility='PRIVATE', approved=false
where owner_key in (select id::text from gaweb.accounts where minor);
delete from gaweb.content_access where content_id in (
    select id from gaweb.content where owner_key in (select id::text from gaweb.accounts where minor)
);
delete from gaweb.members where person in (select id from gaweb.accounts where minor)
    and circle in (select id from gaweb.circles where not classroom);
delete from gaweb.circles where not classroom and owner in (select id from gaweb.accounts where minor);
