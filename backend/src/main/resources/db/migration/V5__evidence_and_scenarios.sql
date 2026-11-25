-- DEMO evidence packs. The zip is the bytes a judge downloads. A failed build does not change the order.

create table evidence_packs (
    sandbox_id text not null references sandboxes (id) on delete cascade,
    order_id text not null,
    zip bytea not null,
    manifest text not null,
    created_at timestamptz not null default now(),
    primary key (sandbox_id, order_id)
);

create table scenario_runs (
    sandbox_id text not null references sandboxes (id) on delete cascade,
    name text not null,
    finished_at timestamptz not null default now(),
    primary key (sandbox_id, name)
);
