create table gaweb.content (
 id bigint primary key check (id between 1 and 9007199254740991),
 owner_key text,
 kind text not null check(kind in ('CURRICULUM','BANK','FOLDER','QUESTION','QUIZ')),
 parent_id bigint references gaweb.content,
 title varchar(1000) not null,
 language text not null check(language in ('ar','en')),
 visibility text not null check(visibility in ('PUBLIC','PRIVATE','UNLISTED','RESTRICTED')),
 published boolean not null,
 data jsonb not null,
 version integer not null default 1,
 approved boolean not null default false
);
create index content_owner on gaweb.content(owner_key,kind,id);
create index content_public on gaweb.content(kind,id) where published and visibility='PUBLIC';
create index content_parent on gaweb.content(parent_id);
create table gaweb.content_access (
 content_id bigint references gaweb.content on delete cascade,
 account_id bigint references gaweb.accounts on delete cascade,
 primary key(content_id,account_id)
);
create table gaweb.content_history (
 content_id bigint references gaweb.content on delete cascade,
 version integer,
 snapshot jsonb not null,
 primary key(content_id,version)
);

insert into gaweb.content(id,kind,title,language,visibility,published,data,approved)
values (1,'CURRICULUM','مصر • نموذج تعليمي تجريبي','ar','PUBLIC',true,'{"country":"EG","level":"COUNTRY","demo":true}',false),
(2,'CURRICULUM','موضوعات عامة','ar','PUBLIC',true,'{"level":"GENERAL"}',false),
(3,'BANK','أسئلة تجريبية • Sample questions','ar','PUBLIC',true,'{"reusable":true}',false);

insert into gaweb.content(id,parent_id,kind,title,language,visibility,published,data,approved)
values (4,3,'QUESTION','مع مريم ٣ علب في كل واحدة ٤ أقلام. معاها كام قلم؟','ar','PUBLIC',true,
'{"type":"MCQ","options":["7","12","16"],"answers":[1],"hint":"اجمع ٤ تلات مرات","explanation":"٣ × ٤ = ١٢","reusable":true,"tags":["رياضيات"]}',true),
(5,3,'QUESTION','A square has four equal sides.','en','PUBLIC',true,
'{"type":"BOOLEAN","options":["True","False"],"answers":[0],"explanation":"All sides of a square are equal.","reusable":true}',true),
(6,3,'QUESTION','اختار كل الأعداد الزوجية','ar','PUBLIC',true,
'{"type":"MULTIPLE","options":["8","11","14"],"answers":[0,2],"explanation":"٨ و١٤ بيقبلوا القسمة على ٢ من غير باقي.","reusable":true}',true);

do $$
declare
 stage text;
 stage_id bigint;
 year_id bigint;
 grade_id bigint;
 term_id bigint;
 next_id bigint := 100;
 label text;
begin
 foreach stage in array array['ابتدائي','إعدادي','ثانوي'] loop
  stage_id := next_id;
  year_id := next_id+1;
  insert into gaweb.content(id,parent_id,kind,title,language,visibility,published,data) values
    (stage_id,1,'CURRICULUM',stage,'ar','PUBLIC',true,'{"level":"STAGE"}'),
    (year_id,stage_id,'CURRICULUM','2026–2027 • '||stage,'ar','PUBLIC',true,'{"level":"YEAR"}');
  next_id := next_id+2;
  for grade in 1..(case when stage='ابتدائي' then 6 else 3 end) loop
   grade_id := next_id;
   next_id := next_id+1;
   label := stage||' '||grade;
   insert into gaweb.content(id,parent_id,kind,title,language,visibility,published,data)
     values (grade_id,year_id,'CURRICULUM',label,'ar','PUBLIC',true,'{"level":"GRADE"}');
   for term in 1..2 loop
    term_id := next_id;
    next_id := next_id+1;
    insert into gaweb.content(id,parent_id,kind,title,language,visibility,published,data)
      values (term_id,grade_id,'CURRICULUM',label||' • الترم '||term,'ar','PUBLIC',true,'{"level":"TERM"}');
   end loop;
  end loop;
 end loop;
end $$;
insert into gaweb.content(id,parent_id,kind,title,language,visibility,published,data) values
(200,103,'CURRICULUM','رياضيات','ar','PUBLIC',true,'{"level":"SUBJECT"}'),
(201,200,'CURRICULUM','الأعداد','ar','PUBLIC',true,'{"level":"UNIT"}'),
(202,201,'CURRICULUM','العد','ar','PUBLIC',true,'{"level":"LESSON"}'),
(203,202,'CURRICULUM','العد لحد عشرة','ar','PUBLIC',true,'{"level":"TOPIC"}');
