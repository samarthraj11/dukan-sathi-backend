-- A shop that forgot its PIN gets a one-time code from its distributor (hashed, expires, limited tries).
alter table users
    add column reset_code_hash       varchar(100),
    add column reset_expires_at      timestamptz,
    add column reset_failed_attempts integer not null default 0;
