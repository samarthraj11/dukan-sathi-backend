#!/usr/bin/env python3
"""Act as the distributor on a locally running server, until the app has distributor screens.

  scripts/distributor.py approve              approve every shop waiting to join
  scripts/distributor.py orders               list orders
  scripts/distributor.py status 1001 PACKED   CONFIRMED, PACKED, ON_THE_WAY, DELIVERED or REJECTED
"""
import json
import sys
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
    login = {"phone": setting("DISTRIBUTOR_PHONE", "9000000001"), "pin": setting("DISTRIBUTOR_PIN", "123456")}
    return call("POST", "/api/auth/login", login)["token"]


def main(args):
    command = args[0] if args else ""
    if command not in ("approve", "orders", "status") or (command == "status" and len(args) != 3):
        sys.exit(__doc__)
    token = sign_in()
    if command == "approve":
        waiting = call("GET", "/api/distributor/shops", token=token)
        for shop in waiting:
            call("POST", f"/api/distributor/shops/{shop['shopId']}/approve", token=token)
            print("Approved", shop["phone"])
        print(f"{len(waiting)} approved")
        return
    orders = call("GET", "/api/distributor/orders", token=token)
    if command == "orders":
        for order in orders:
            print(f"#{order['number']}  {order['shopPhone']}  Rs {order['total']}  {order['status']}")
        return
    match = [o for o in orders if str(o["number"]) == args[1].lstrip("#")]
    if not match:
        sys.exit("No such order")
    call("POST", f"/api/distributor/orders/{match[0]['id']}/status", {"status": args[2].upper()}, token)
    print(f"#{match[0]['number']} is now {args[2].upper()}")


if __name__ == "__main__":
    main(sys.argv[1:])
