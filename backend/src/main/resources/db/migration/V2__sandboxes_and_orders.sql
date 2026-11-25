-- DEMO data only. These tables never receive a real Bybit order or a real bank credit.

create table sandboxes (
    id text primary key,
    token_hash text not null unique,
    creator_ip_hash text not null,
    expires_at timestamptz not null,
    next_poll_at timestamptz not null,
    poll_failures int not null default 0,
    release_locked boolean not null default false,
    created_at timestamptz not null default now()
);

create index sandboxes_expires_at_idx on sandboxes (expires_at);
create index sandboxes_next_poll_idx on sandboxes (next_poll_at);

create table mock_bybit_orders (
    sandbox_id text not null references sandboxes (id) on delete cascade,
    order_id text not null,
    side int not null,
    token_id text not null,
    currency_id text not null,
    price text not null,
    quantity text not null,
    amount text not null,
    status int not null,
    buyer_real_name text not null,
    seller_real_name text not null,
    create_date timestamptz not null,
    primary key (sandbox_id, order_id)
);

create table mock_bybit_messages (
    sandbox_id text not null references sandboxes (id) on delete cascade,
    order_id text not null,
    msg_uuid text not null,
    message text not null,
    created_at timestamptz not null default now(),
    primary key (sandbox_id, msg_uuid)
);

create table orders (
    sandbox_id text not null references sandboxes (id) on delete cascade,
    id text not null,
    side int,
    token_id text,
    quantity text,
    amount_kobo bigint,
    currency_id text,
    buyer_real_name text,
    seller_real_name text,
    bybit_status int not null,
    bybit_created_at timestamptz,
    state text not null,
    state_reason text,
    screen_version int not null default 0,
    raw jsonb not null,
    updated_at timestamptz not null default now(),
    primary key (sandbox_id, id)
);
