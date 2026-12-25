-- Totals per day and nothing about anyone in particular.
create table daily_stat (
  day date not null,
  name text not null,
  value bigint not null,
  primary key (day, name)
);
