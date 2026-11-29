-- Explicit sandbox lifecycle. Expiry is a status change; deletion follows it.

alter table sandboxes add column status text not null default 'ACTIVE';

update sandboxes set status = 'EXPIRED' where expires_at <= now();
