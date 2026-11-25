-- Glasses pairing and the one-shot release record. Codes are hashed. The session
-- token sits in token_plain only until the glasses poll consumes it.

alter table audit_log add column at_iso text;
alter table orders add column notice_sent_at timestamptz;

create table pairings (
    id uuid primary key,
    code_hash text not null,
    status text not null,
    expires_at timestamptz not null,
    sandbox_id text,
    token_plain text,
    created_at timestamptz not null default now()
);

create index pairings_code_hash_idx on pairings (code_hash);
create index pairings_pending_idx on pairings (status, expires_at);

create table device_sessions (
    token_hash text primary key,
    sandbox_id text not null references sandboxes (id) on delete cascade,
    revoked_at timestamptz,
    focus_order_id text,
    version int not null default 1,
    focus_screen_version int,
    press_started_at timestamptz,
    armed_until timestamptz,
    armed_order_id text,
    armed_screen_version int,
    created_at timestamptz not null default now()
);

create index device_sessions_sandbox_idx on device_sessions (sandbox_id);

create table pairing_failures (
    sandbox_id text not null,
    at timestamptz not null
);

create table pair_starts (
    ip_hash text not null,
    at timestamptz not null
);

create table release_calls (
    sandbox_id text not null references sandboxes (id) on delete cascade,
    order_id text not null,
    created_at timestamptz not null default now(),
    primary key (sandbox_id, order_id)
);
