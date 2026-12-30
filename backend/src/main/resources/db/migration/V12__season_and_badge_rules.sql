create table gaweb.seasons(
    id int generated always as identity primary key,
    en varchar(100) not null,
    ar varchar(100) not null,
    starts date not null,
    ends date not null check(ends >= starts),
    exclude using gist(daterange(starts,ends,'[]') with &&)
);
create table gaweb.achievements(
    id int generated always as identity primary key,
    en varchar(100) not null,
    ar varchar(100) not null,
    metric text not null check(metric in ('MATCHES','WINS','XP','DAYS')),
    goal int not null check(goal>0)
);
insert into gaweb.achievements(en,ar,metric,goal) values
    ('First steps','أول خطوة','MATCHES',1),
    ('On a roll','مكملين','DAYS',7),
    ('Ranked champion','بطل التصنيف','WINS',10);
