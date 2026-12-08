-- Supabase can serve tables in "public" through its own web API. With row level security on and no
-- policies, that API can read nothing. The backend owns the tables, so it is not affected.
alter table distributors enable row level security;
alter table users enable row level security;
alter table sessions enable row level security;
alter table shop_distributors enable row level security;
alter table products enable row level security;
alter table orders enable row level security;
alter table order_items enable row level security;
alter table order_events enable row level security;
