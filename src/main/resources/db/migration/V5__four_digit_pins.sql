-- PINs are 4 digits now. An existing join PIN keeps its last 4 digits.
alter table distributors drop constraint distributors_join_pin;

update distributors set join_pin = right(join_pin, 4);

alter table distributors
    alter column join_pin type varchar(4),
    alter column join_pin set default lpad(floor(random() * 10000)::int::text, 4, '0'),
    add constraint distributors_join_pin check (join_pin ~ '^[0-9]{4}$');
