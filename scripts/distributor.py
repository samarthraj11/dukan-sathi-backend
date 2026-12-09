#!/usr/bin/env python3
"""Act as the distributor on a locally running server, until the app has distributor screens.

  scripts/distributor.py pin                  the PIN shops type to add this distributor
  scripts/distributor.py orders               list orders
  scripts/distributor.py reset 98765xxxxx     one-time code for a shop that forgot its PIN
  scripts/distributor.py telegram             send new orders to a Telegram chat (needs TELEGRAM_BOT_TOKEN)
  scripts/distributor.py status 1001 PACKED   CONFIRMED, PACKED, ON_THE_WAY, DELIVERED or REJECTED
"""
import json
import sys
import time
import urllib.error
import urllib.request

from settings import setting

BASE = "http://localhost:8080"


def call(method, path, body=None, token=None, headers=None):
    headers = {"Content-Type": "application/json", **(headers or {})}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request, timeout=10) as response:
            text = response.read()
            return json.loads(text) if text else None
    except urllib.error.HTTPError as error:
        sys.exit(f"{error.code}: {error.read().decode()}")
    except urllib.error.URLError:
        sys.exit("The server is not running on " + BASE)


def sign_in():
    # The defaults are the test login created by the dev profile.
    login = {"phone": setting("DISTRIBUTOR_PHONE", "9000000001"), "pin": setting("DISTRIBUTOR_PIN", "1234")}
    return call("POST", "/api/auth/login", login)["token"]


def main(args):
    command = args[0] if args else ""
    if command not in ("pin", "orders", "status", "reset", "telegram") or (command == "status" and len(args) != 3) or (command == "reset" and len(args) != 2):
        sys.exit(__doc__)
    token = sign_in()
    if command == "telegram":
        reply = call("POST", "/api/distributor/telegram/link", token=token)
        print("Open this on the phone that should get the orders, then press Start in Telegram:")
        print(reply["link"])
        for _ in range(60):
            time.sleep(3)
            if call("POST", "/api/distributor/telegram/check", token=token)["linked"]:
                print("Connected. New orders will be sent to that chat.")
                return
        sys.exit("Not connected yet. Run this command again after pressing Start.")
    if command == "reset":
        shops = [s for s in call("GET", "/api/distributor/shops", token=token) if s["phone"] == args[1]]
        if not shops:
            sys.exit("That number has not added this distributor")
        reply = call("POST", f"/api/distributor/shops/{shops[0]['shopId']}/reset-code", token=token)
        print(f"Tell the shop this code: {reply['code']} (works once, for {reply['validMinutes']} minutes)")
        return
    if command == "pin":
        print(call("GET", "/api/distributor/join-pin", token=token)["pin"])
        return
    orders = call("GET", "/api/distributor/orders", token=token)
    if command == "orders":
        for order in orders:
            print(f"#{order['number']}  {order['shopPhone']}  {order['pcs']} pcs  {order['status']}")
        return
    match = [o for o in orders if str(o["number"]) == args[1].lstrip("#")]
    if not match:
        sys.exit("No such order")
    call("POST", f"/api/distributor/orders/{match[0]['id']}/status", {"status": args[2].upper()}, token)
    print(f"#{match[0]['number']} is now {args[2].upper()}")


if __name__ == "__main__":
    main(sys.argv[1:])
