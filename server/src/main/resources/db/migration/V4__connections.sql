create table recent (
  owner_id uuid not null references principal on delete cascade,
  partner_id uuid not null references principal on delete cascade,
  encounter_id uuid not null,
  partner_name text not null,
  partner_avatar text not null,
  own_name text not null,
  own_avatar text not null,
  -- Outlives the request itself: one request per encounter, even after it expires.
  requested_at timestamptz,
  ended_at timestamptz not null,
  expires_at timestamptz not null,
  primary key (owner_id, partner_id)
);
create index recent_order on recent (owner_id, ended_at desc);
create index recent_partner on recent (partner_id);
create index recent_expiry on recent (expires_at);

create table connection_request (
  id uuid primary key,
  low_id uuid not null references principal on delete cascade,
  high_id uuid not null references principal on delete cascade,
  sender_id uuid not null,
  encounter_id uuid not null,
  sender_name text not null,
  sender_avatar text not null,
  recipient_name text not null,
  recipient_avatar text not null,
  created_at timestamptz not null,
  declined_at timestamptz,
  expires_at timestamptz not null,
  check (low_id < high_id),
  check (sender_id in (low_id, high_id)),
  unique (sender_id, encounter_id)
);
create unique index one_open_request on connection_request (low_id, high_id)
  where declined_at is null;
create index request_high on connection_request (high_id);
create index request_expiry on connection_request (expires_at);

create table connection (
  id uuid primary key,
  low_id uuid not null references principal on delete cascade,
  high_id uuid not null references principal on delete cascade,
  low_name text not null,
  low_avatar text not null,
  high_name text not null,
  high_avatar text not null,
  created_at timestamptz not null,
  check (low_id < high_id),
  unique (low_id, high_id)
);
create index connection_high on connection (high_id);

-- Unlogged on purpose: PostgreSQL keeps these rows out of the write-ahead log and base backups, so
-- a message that has expired cannot come back from a restore. A database crash empties the table.
create unlogged table connection_message (
  id bigint generated always as identity primary key,
  connection_id uuid not null references connection on delete cascade,
  sender_id uuid not null,
  client_message_id uuid not null,
  body text not null,
  created_at timestamptz not null,
  expires_at timestamptz not null,
  unique (connection_id, sender_id, client_message_id)
) with (autovacuum_vacuum_scale_factor = 0.01, autovacuum_vacuum_threshold = 50);
create index message_order on connection_message (connection_id, id);
create index message_expiry on connection_message (expires_at);
