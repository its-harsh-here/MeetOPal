create table principal (
  id uuid primary key,
  token_hash bytea not null unique,
  name text not null,
  avatar text not null,
  created_at timestamptz not null,
  idle_expires_at timestamptz not null,
  absolute_expires_at timestamptz not null,
  suspended_until timestamptz
);

create index principal_idle_expiry on principal (idle_expires_at);
create index principal_absolute_expiry on principal (absolute_expires_at);
