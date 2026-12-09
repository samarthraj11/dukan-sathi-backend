-- Where a distributor hears about new orders: the Telegram chat that started the bot with a one-time link code.
alter table distributors
    add column telegram_chat_id   bigint,
    add column telegram_link_code varchar(20);
