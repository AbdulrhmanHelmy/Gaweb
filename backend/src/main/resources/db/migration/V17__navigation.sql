alter table gaweb.content add column archived boolean not null default false,
 add column created_at timestamptz, add column updated_at timestamptz;
alter table gaweb.content alter column created_at set default now(),
 alter column updated_at set default now();

create function gaweb.visible(item bigint, viewer text, direct boolean)
returns boolean language sql stable as $$
 with recursive lineage as (
  select id,parent_id,visibility,published,owner_key,archived from gaweb.content where id=item
  union select c.id,c.parent_id,c.visibility,c.published,c.owner_key,c.archived
   from gaweb.content c join lineage l on l.parent_id=c.id
 )
 select coalesce(bool_and(not archived and (owner_key is not distinct from viewer and viewer is not null
   or published and (visibility='PUBLIC' or direct and visibility='UNLISTED'
     or visibility='RESTRICTED' and exists(select from gaweb.content_access a
       where a.content_id=lineage.id and a.account_id=viewer::bigint)))),false) from lineage
$$;

create view gaweb.discoverable as select * from gaweb.content
 where published and visibility='PUBLIC' and gaweb.visible(id,null,false);

create index content_question_text on gaweb.content(parent_id,lower(btrim(title)))
 where kind='QUESTION' and not archived;
create index curriculum_level on gaweb.content((data->>'level')) where kind='CURRICULUM';

insert into gaweb.content(id,parent_id,kind,title,language,visibility,published,data)
select 700+n,grade.id,'CURRICULUM',branch.ar,'ar','PUBLIC',true,
 jsonb_build_object('level','BRANCH','en',branch.en,'demo',true)
from (select id,row_number() over(order by id) g from gaweb.content
 where kind='CURRICULUM' and data->>'level'='GRADE' and id between 102 and 141) grade
cross join (values (1,'علمي','Science'),(2,'أدبي','Literature'),
 (3,'علمي علوم','Natural sciences'),(4,'علمي رياضة','Mathematics')) branch(k,ar,en)
cross join lateral (select grade.g*10+branch.k n) ids
where (grade.g=11 and k<=2 or grade.g=12 and k>=2) on conflict do nothing;
