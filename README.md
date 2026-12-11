# Dukaan Saathi backend

API for the [Dukaan Saathi](https://github.com/samarthraj11/dukan-sathi) order app. Kotlin, Spring Boot 4, PostgreSQL.

## Run locally

Needs Docker running. Java is downloaded by Gradle.

```bash
docker compose up -d
```

```bash
./gradlew bootRun --args='--spring.profiles.active=dev'
```

In IntelliJ, pick **Run backend** next to the run button (it runs `bootRun` and reads `.env`).

The `dev` profile adds a test distributor (9000000001, PIN 1234) with 13 products.

## Use it from the app

The debug build calls `http://localhost:8080`. With the emulator or phone connected, forward that to your computer
(repeat after reconnecting the device):

```bash
adb reverse tcp:8080 tcp:8080
```

## Add a distributor

Insert a row in the `distributors` table (Supabase table editor) with just `name` and `phone`. The
database creates its `join_pin`; give that PIN to shops. They search the name in the app, type the PIN and
are added. To change the PIN, edit the cell. Add its items in `products` with `distributor_id`, `name`
and `pack_size`.

The app has no distributor screens yet. With a distributor's number, `scripts/distributor.py 98765xxxxx pin` shows
the join PIN, `reset 91234xxxxx` gives a shop that forgot its PIN a one-time code, `orders` lists orders and `status 1001 ON_THE_WAY` moves one.

## Test

```bash
./gradlew test
```

## Supabase

Copy `.env.example` to `.env` and fill it from the Supabase dashboard (Connect, then **Session pooler**).
Tables are created on the first start. Do not use the `dev` profile there: it adds a distributor with a
public test PIN. Onboard real distributors with the admin call below.

Then, with the server running and `ADMIN_KEY` in `.env`, create the distributor (name, number, first PIN) and its
catalogue (edit `scripts/products.json` and run it again to change the catalogue):

```bash
scripts/setup_distributor.py "Vaishnavi Entp" 98765xxxxx 1234
```

## Settings

| Variable | Purpose |
|---|---|
| `DATABASE_URL`, `DATABASE_USER`, `DATABASE_PASSWORD` | PostgreSQL (JDBC URL) |
| `ADMIN_KEY` | Required to onboard distributors; admin calls are refused while empty |
| `PORT` | Default 8080 |

## API

Send `Authorization: Bearer <token>` except where marked open. Errors are `{"code", "message"}`.
There are no prices: they differ from shop to shop and are not built yet. Quantities are `peti` and `bundle` (1 peti = 12 bundles = 144 packets).

| Who | Call | Does |
|---|---|---|
| open | `POST /api/auth/status` `{phone}` | Has this number a PIN? |
| open | `POST /api/auth/register` `{phone, pin, shopName?}` | New shop |
| open | `POST /api/auth/login` `{phone, pin}` | Token and role; 5 wrong PINs lock for 15 minutes |
| open | `POST /api/auth/reset-pin` `{phone, code, pin}` | New PIN with a distributor's reset code; signs in and logs out the other phones |
| any | `POST /api/auth/logout` | End this session |
| any | `GET`, `PATCH /api/me` | Profile, shop name |
| shop | `DELETE /api/me` `{pin}` | Delete account |
| shop | `GET /api/distributors` | My distributors and their approval |
| shop | `GET /api/distributors/search?name=` | Find a distributor (2 letters or more) |
| shop | `POST /api/distributors/{id}/join` `{pin}` | Add it with the PIN it gave; 5 wrong PINs lock for 15 minutes |
| shop | `GET /api/distributors/{id}/products` | Catalogue, once added |
| shop | `POST /api/orders` `{distributorId, requestId, items}` | Place an order; safe to retry with the same `requestId` |
| shop | `GET /api/orders`, `/api/orders/{id}` | My orders |
| distributor | `GET /api/distributor/join-pin` | PIN to give shops |
| distributor | `GET /api/distributor/shops` | Shops that added you |
| distributor | `POST /api/distributor/telegram/link`, then `/check` | Connects a Telegram chat; new orders are sent there (needs `TELEGRAM_BOT_TOKEN`) |
| distributor | `POST /api/distributor/shops/{shopId}/reset-code` | One-time 6-digit code for a shop that forgot its PIN (15 minutes, 5 tries) |
| distributor | `POST /api/distributor/shops/{shopId}/reject` or `/approve` | Block or unblock a shop |
| distributor | `GET`, `POST /api/distributor/products`, `PUT /{id}` | Products, stock, offers |
| distributor | `GET /api/distributor/orders?status=`, `/{id}` | Order inbox |
| distributor | `POST /api/distributor/orders/{id}/status` `{status}` | CONFIRMED, PACKED, ON_THE_WAY, DELIVERED, REJECTED |
| platform | `POST /api/admin/distributors` `{name, phone, pin}` with `X-Admin-Key` | Onboard a distributor |

## Not built yet

OTP (so anyone can register a number that is not theirs), request rate limits,
per-shop prices, free-bundle offers, ledger and payments, push notifications.

## Telegram order alerts

1. In Telegram, message **@BotFather**, send `/newbot` and copy the token it gives you.
2. Put it in `.env` as `TELEGRAM_BOT_TOKEN=...` and restart the backend.
3. For each distributor run `scripts/distributor.py <their number> telegram`, open the link it prints on the phone that should get the orders, and press **Start**.

After that every order a shop places is sent to that chat with the shop, the items and the total. A Telegram failure never stops an order.

### Updating orders from Telegram

Each alert has buttons under it: **Confirm** or **Reject**, then **Packed**, **On the way**, **Delivered**.
Tapping one moves the order (same rules as `POST /api/distributor/orders/{id}/status`), rewrites the message
with the new status and shows only the next buttons. Only the chat linked to that distributor can change its orders.

Telegram sends the taps (and the **Start** press when linking) to `POST /api/telegram/webhook`. The server registers
that address with Telegram on every start, using `PUBLIC_URL`, or `RENDER_EXTERNAL_URL` which Render sets by itself.
On a laptop neither is set, so the webhook is not registered, buttons do not work there and linking falls back to polling.
Only one server should have a public address for a bot: Telegram sends taps to the last one that registered.

## Deploy

The `Dockerfile` builds and starts the server, so any host that runs Docker works (Render, Cloud Run, Koyeb).
On Render pick **Docker** as the language, leave the start command empty, and add `DATABASE_URL`,
`DATABASE_USER`, `DATABASE_PASSWORD`, `ADMIN_KEY` and `TELEGRAM_BOT_TOKEN` under Environment.

### Keeping a free Render service awake

Render's free plan sleeps after 15 idle minutes and takes about a minute to wake. A monitor such as
UptimeRobot (free, 5-minute interval) can call `https://<your-service>.onrender.com/api/health` to keep it awake.
That call also touches the database, which stops a free Supabase project from pausing.

## Privacy policy and account deletion pages

The Play Store needs two public pages. The backend serves them: `/privacy` and `/delete-account`
(for example `https://dukan-sathi-backend.onrender.com/privacy`). Both end with a contact email, which is set
in `LegalPages.kt`. If the app starts collecting anything new, update that file too.

## Default distributor

A distributor with `auto_add = true` (a column in the `distributors` table) is added to every new shop when it signs up,
with no join PIN. It is Vaishnavi Entp today. Shops that signed up earlier are not changed: add them by hand in `shop_distributors`.
