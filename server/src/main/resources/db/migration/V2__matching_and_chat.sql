create table queue_entry (
  principal_id uuid primary key references principal on delete cascade,
  enqueued_at timestamptz not null
);
create index queue_order on queue_entry (enqueued_at, principal_id);

-- Who talked to whom and when. Never what they said.
create table chat (
  id uuid primary key,
  low_id uuid not null,
  high_id uuid not null,
  started_at timestamptz not null,
  spoke boolean not null default false,
  ended_at timestamptz,
  end_reason text,
  check (low_id < high_id)
);
create index rematch on chat (low_id, high_id, ended_at);
create index chat_ended on chat (ended_at) where ended_at is not null;

create table chat_member (
  chat_id uuid not null references chat on delete cascade,
  principal_id uuid not null references principal on delete cascade,
  name text not null,
  avatar text not null,
  active boolean not null,
  primary key (chat_id, principal_id)
);
-- The backstop if the relationship lock is ever forgotten.
create unique index one_active_chat on chat_member (principal_id) where active;

create table block (
  low_id uuid not null references principal on delete cascade,
  high_id uuid not null references principal on delete cascade,
  blocker_id uuid not null,
  created_at timestamptz not null,
  primary key (low_id, high_id, blocker_id),
  check (low_id < high_id)
);
create index block_high on block (high_id);
