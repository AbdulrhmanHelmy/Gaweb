alter table gaweb.circles add column opening timestamptz, add column deadline timestamptz;
create index attempts_class_report on gaweb.attempts(account_id,question_id,attempted_at,id) include(correct);
