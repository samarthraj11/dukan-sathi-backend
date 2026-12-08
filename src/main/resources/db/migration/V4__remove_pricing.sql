-- Prices differ from shop to shop and will be modelled separately. The values removed here were placeholders.
alter table products drop column bundle_price;
alter table orders drop column subtotal, drop column gst, drop column total;
alter table order_items drop column bundle_price, drop column line_total;
