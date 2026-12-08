#!/usr/bin/env python3
"""Create the distributor and load scripts/products.json into a running server.

Reads DISTRIBUTOR_NAME, DISTRIBUTOR_PHONE, DISTRIBUTOR_PIN and ADMIN_KEY from .env.
Safe to run again: edit prices in products.json and rerun to update them.
"""
import json
from pathlib import Path

from distributor import call, sign_in
from settings import setting


def main():
    phone = setting("DISTRIBUTOR_PHONE")
    if not call("POST", "/api/auth/status", {"phone": phone})["registered"]:
        body = {"name": setting("DISTRIBUTOR_NAME"), "phone": phone, "pin": setting("DISTRIBUTOR_PIN")}
        call("POST", "/api/admin/distributors", body, headers={"X-Admin-Key": setting("ADMIN_KEY")})
        print("Distributor created")
    token = sign_in()
    existing = {p["code"]: p["id"] for p in call("GET", "/api/distributor/products", token=token)}
    wanted = json.loads(Path(__file__).with_name("products.json").read_text())
    for product in wanted:
        if product["code"] in existing:
            call("PUT", f"/api/distributor/products/{existing[product['code']]}", product, token)
        else:
            call("POST", "/api/distributor/products", product, token)
    print(f"{len(wanted)} products saved ({len(wanted) - len(existing)} new)")


if __name__ == "__main__":
    main()
