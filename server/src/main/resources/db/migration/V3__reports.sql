-- No foreign keys to principal: a report outlives the session of anyone involved.
create table report (
  id uuid primary key,
  reporter_id uuid not null,
  request_id uuid not null,
  reported_id uuid not null,
  source text not null,
  source_id uuid not null,
  category text not null,
  note text not null,
  reporter_name text not null,
  reported_name text not null,
  has_text boolean not null,
  state text not null default 'OPEN',
  created_at timestamptz not null,
  expires_at timestamptz not null,
  unique (reporter_id, request_id)
);
create index report_queue on report (state, created_at);
create index report_person on report (reported_id, created_at);
create index report_expiry on report (expires_at);

create table report_evidence (
  report_id uuid not null references report on delete cascade,
  position int not null,
  from_reported boolean not null,
  body text not null,
  sent_at timestamptz not null,
  expires_at timestamptz not null,
  primary key (report_id, position)
) with (autovacuum_vacuum_scale_factor = 0.01, autovacuum_vacuum_threshold = 20);
create index report_evidence_expiry on report_evidence (expires_at);

create table report_audit (
  id bigint generated always as identity primary key,
  report_id uuid not null,
  moderator text not null,
  action text not null,
  at timestamptz not null,
  expires_at timestamptz not null
);
create index report_audit_expiry on report_audit (expires_at);
