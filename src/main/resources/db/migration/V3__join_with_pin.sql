-- Shops add a distributor by searching its name and typing a PIN the distributor gives them.
-- Rows can be added by hand (Supabase table editor), so the database fills and checks what it can.
alter table distributors
    add column join_pin varchar(6) not null default lpad(floor(random() * 1000000)::int::text, 6, '0'),
    add constraint distributors_name check (length(trim(name)) > 0),
    add constraint distributors_phone check (phone ~ '^[6-9][0-9]{9}$'),
    add constraint distributors_join_pin check (join_pin ~ '^[0-9]{6}$');

alter table products
    alter column code set default substr(md5(random()::text), 1, 10),
    alter column stock set default 'IN',
    add constraint products_stock check (stock in ('IN', 'LOW', 'OUT'));

alter table users
    add column join_failed_attempts integer not null default 0,
    add column join_locked_until timestamptz;
