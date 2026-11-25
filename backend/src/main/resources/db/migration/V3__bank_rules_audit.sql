-- DEMO bank credits only. Nothing here is a real transfer.

alter table orders add column name_score numeric(6, 3);

create table bank_credits (
    id uuid primary key,
    sandbox_id text not null references sandboxes (id) on delete cascade,
    reference text not null,
    session_id text,
    amount_kobo bigint not null,
    sender_name text not null,
    narration text,
    paid_at timestamptz not null,
    raw_body bytea not null,
    signature_header text not null,
    bound_order_id text,
    processed_at timestamptz,
    created_at timestamptz not null default now()
);

create unique index bank_credits_reference_idx on bank_credits (sandbox_id, reference);

create table verdicts (
    id uuid primary key,
    sandbox_id text not null references sandboxes (id) on delete cascade,
    order_id text not null,
    credit_id uuid not null references bank_credits (id) on delete cascade,
    outcome text not null,
    name_score numeric(6, 3) not null,
    checks jsonb not null,
    created_at timestamptz not null default now()
);

create table audit_log (
    sandbox_id text not null references sandboxes (id) on delete cascade,
    order_id text not null,
    seq bigint not null,
    at timestamptz not null,
    actor text not null,
    event text not null,
    data jsonb not null,
    prev_hash char(64) not null,
    hash char(64) not null,
    primary key (sandbox_id, order_id, seq)
);
