#!/usr/bin/env python3
"""Create a distributor and load scripts/products.json into a running server.

  scripts/setup_distributor.py "Vaishnavi Entp" 98765xxxxx 1234    name, 10 digit number, first 4 digit PIN

The ADMIN_KEY comes from .env. Safe to run again for the same number: it only updates the catalogue, so
edit products.json and rerun to change it.
"""
import json
import sys
from pathlib import Path

from distributor import call, sign_in
from settings import setting


def main(args):
    if len(args) != 3:
        sys.exit(__doc__)
    name, phone, pin = args
    if not call("POST", "/api/auth/status", {"phone": phone})["registered"]:
        call("POST", "/api/admin/distributors", {"name": name, "phone": phone, "pin": pin}, headers={"X-Admin-Key": setting("ADMIN_KEY")})
        print("Distributor created")
    token = sign_in(phone)
    existing = {p["code"]: p["id"] for p in call("GET", "/api/distributor/products", token=token)}
    wanted = json.loads(Path(__file__).with_name("products.json").read_text())
    for product in wanted:
        if product["code"] in existing:
            call("PUT", f"/api/distributor/products/{existing[product['code']]}", product, token)
        else:
            call("POST", "/api/distributor/products", product, token)
    print(f"{len(wanted)} products saved ({len(wanted) - len(existing)} new)")


if __name__ == "__main__":
    main(sys.argv[1:])
