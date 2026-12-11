-- A distributor marked auto_add is added to every new shop at sign-up, with no join PIN needed.
alter table distributors add column auto_add boolean not null default false;

-- Today's only distributor. To change the default later, update this column in the table editor.
update distributors set auto_add = true where name = 'Vaishnavi Entp';
