#!/usr/bin/env python3
"""Generate idempotent PostgreSQL INSERT/UPSERT SQL from MDMS Area.json and RLProperty.json files.

Usage:
    python migrate_mdms_to_sql.py --area path/to/Area.json --property path/to/RLProperty.json --out migration.sql
    python migrate_mdms_to_sql.py --dir path/to/mdms/pb --out all_ulbs_migration.sql
"""

import argparse
import glob
import json
import os
import time
import uuid


def sql_str(value):
    if value is None:
        return "NULL"
    escaped = str(value).replace("'", "''")
    return f"'{escaped}'"


def sql_num(value):
    if value is None or str(value).strip() == "":
        return "NULL"
    return str(float(value) if "." in str(value) else int(value))


def sql_double(value):
    if value is None or str(value).strip() == "":
        return "NULL"
    return str(float(value))


def sql_bool(value, default=True):
    if value is None:
        return "true" if default else "false"
    return "true" if bool(value) else "false"


def generate_area_sql(data, now_ms, actor):
    tenant_id = (data.get("tenantId") or "").strip()
    areas = data.get("Area") or data.get("Areas") or []
    lines = []
    for item in areas:
        code = (item.get("code") or "").strip()
        name = (item.get("name") or "").strip()
        if not tenant_id or not code or not name:
            continue
        is_active = sql_bool(item.get("isActive"), True)
        pk_id = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"area:{tenant_id}:{code}"))
        lines.append(
            "INSERT INTO public.eg_rl_area "
            "(id, tenant_id, code, name, is_active, created_time, created_by, lastmodified_time, lastmodified_by) "
            f"VALUES ({sql_str(pk_id)}, {sql_str(tenant_id)}, {sql_str(code)}, {sql_str(name)}, "
            f"{is_active}, {now_ms}, {sql_str(actor)}, {now_ms}, {sql_str(actor)}) "
            "ON CONFLICT (tenant_id, code) DO UPDATE SET "
            "name = EXCLUDED.name, is_active = EXCLUDED.is_active, "
            "lastmodified_time = EXCLUDED.lastmodified_time, lastmodified_by = EXCLUDED.lastmodified_by;"
        )
    return lines


def generate_property_sql(data, now_ms, actor):
    tenant_id = (data.get("tenantId") or "").strip()
    props = data.get("RLProperty") or data.get("RLProperties") or []
    lines = []
    for item in props:
        prop_id = (item.get("propertyId") or "").strip()
        prop_name = (item.get("propertyName") or "").strip()
        if not tenant_id or not prop_id or not prop_name:
            continue
        pk_id = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"prop:{tenant_id}:{prop_id}"))
        geo = item.get("geoLocation") or {}
        area_code = (item.get("areaCode") or "").strip() or None
        base_rent = None if item.get("baseRent") is None else str(item.get("baseRent")).strip()
        sec_dep = None if item.get("securityDeposit") is None else str(item.get("securityDeposit")).strip()

        lines.append(
            "INSERT INTO public.eg_rl_property "
            "(id, property_id, tenant_id, property_name, allotment_type, property_size_or_area, "
            "address, area_code, latitude, longitude, property_image, base_rent, security_deposit, "
            "type, fees_period_cycle, penalty_type, penalty_rate, penalty_flat_amount, is_active, "
            "created_time, created_by, lastmodified_time, lastmodified_by) "
            f"VALUES ({sql_str(pk_id)}, {sql_str(prop_id)}, {sql_str(tenant_id)}, {sql_str(prop_name)}, "
            f"{sql_str(item.get('allotmentType'))}, {sql_num(item.get('propertySizeOrArea'))}, "
            f"{sql_str(item.get('address'))}, {sql_str(area_code)}, "
            f"{sql_double(geo.get('latitude'))}, {sql_double(geo.get('longitude'))}, "
            f"{sql_str(item.get('propertyImage'))}, {sql_str(base_rent)}, {sql_str(sec_dep)}, "
            f"{sql_str(item.get('type'))}, {sql_str(item.get('feesPeriodCycle'))}, "
            f"{sql_str(item.get('penaltyType'))}, {sql_num(item.get('penaltyRate'))}, "
            f"{sql_num(item.get('penaltyFlatAmount'))}, {sql_bool(item.get('isActive'), True)}, "
            f"{now_ms}, {sql_str(actor)}, {now_ms}, {sql_str(actor)}) "
            "ON CONFLICT (tenant_id, property_id) DO UPDATE SET "
            "property_name = EXCLUDED.property_name, allotment_type = EXCLUDED.allotment_type, "
            "property_size_or_area = EXCLUDED.property_size_or_area, address = EXCLUDED.address, "
            "area_code = EXCLUDED.area_code, latitude = EXCLUDED.latitude, longitude = EXCLUDED.longitude, "
            "property_image = EXCLUDED.property_image, base_rent = EXCLUDED.base_rent, "
            "security_deposit = EXCLUDED.security_deposit, type = EXCLUDED.type, "
            "fees_period_cycle = EXCLUDED.fees_period_cycle, penalty_type = EXCLUDED.penalty_type, "
            "penalty_rate = EXCLUDED.penalty_rate, penalty_flat_amount = EXCLUDED.penalty_flat_amount, "
            "is_active = EXCLUDED.is_active, lastmodified_time = EXCLUDED.lastmodified_time, "
            "lastmodified_by = EXCLUDED.lastmodified_by;"
        )

        rents = item.get("rents") or []
        if rents:
            lines.append(
                f"DELETE FROM public.eg_rl_property_rent_period WHERE property_pk_id = {sql_str(pk_id)};"
            )
            for idx, rp in enumerate(rents):
                from_p = (rp.get("fromPeriod") or "").strip()
                to_p = (rp.get("toPeriod") or "").strip() or None
                rent_val = rp.get("rent")
                if not from_p or rent_val is None:
                    continue
                rp_id = str(uuid.uuid5(uuid.NAMESPACE_DNS, f"rent:{tenant_id}:{prop_id}:{idx}:{from_p}"))
                lines.append(
                    "INSERT INTO public.eg_rl_property_rent_period "
                    "(id, property_pk_id, tenant_id, from_period, to_period, rent, active, "
                    "created_time, created_by, lastmodified_time, lastmodified_by) "
                    f"VALUES ({sql_str(rp_id)}, {sql_str(pk_id)}, {sql_str(tenant_id)}, "
                    f"{sql_str(from_p)}, {sql_str(to_p)}, {sql_num(rent_val)}, true, "
                    f"{now_ms}, {sql_str(actor)}, {now_ms}, {sql_str(actor)});"
                )
    return lines


def main():
    parser = argparse.ArgumentParser(description="Convert MDMS Area/RLProperty JSONs to PostgreSQL SQL.")
    parser.add_argument("--area", action="append", default=[], help="Path to Area.json file")
    parser.add_argument("--property", action="append", default=[], help="Path to RLProperty.json file")
    parser.add_argument("--dir", help="Root MDMS directory to scan recursively for Area.json and RLProperty.json")
    parser.add_argument("--actor", default="MDMS_MIGRATION", help="created_by/lastmodified_by value")
    parser.add_argument("--out", required=True, help="Output .sql file path")
    args = parser.parse_args()

    area_files = list(args.area)
    prop_files = list(args.property)

    if args.dir:
        area_files.extend(glob.glob(os.path.join(args.dir, "**", "Area.json"), recursive=True))
        prop_files.extend(glob.glob(os.path.join(args.dir, "**", "RLProperty.json"), recursive=True))

    now_ms = int(time.time() * 1000)
    sql_lines = ["BEGIN;"]

    for path in sorted(set(area_files)):
        with open(path, "r", encoding="utf-8") as f:
            sql_lines.extend(generate_area_sql(json.load(f), now_ms, args.actor))

    for path in sorted(set(prop_files)):
        with open(path, "r", encoding="utf-8") as f:
            sql_lines.extend(generate_property_sql(json.load(f), now_ms, args.actor))

    sql_lines.append(
        "SELECT setval('public.seq_eg_rl_property_id', "
        "GREATEST(COALESCE((SELECT MAX(CASE WHEN property_id ~ '^[A-Za-z]+-RL-[A-Za-z]{2,5}[0-9]{4}([0-9]+)$' "
        "THEN substring(property_id FROM '^[A-Za-z]+-RL-[A-Za-z]{2,5}[0-9]{4}([0-9]+)$')::bigint ELSE 0 END) "
        "FROM public.eg_rl_property), 0), 1), true) "
        "WHERE EXISTS (SELECT 1 FROM public.eg_rl_property WHERE property_id ~ '^[A-Za-z]+-RL-[A-Za-z]{2,5}[0-9]{4}([0-9]+)$');"
    )
    sql_lines.append("COMMIT;")

    with open(args.out, "w", encoding="utf-8", newline="\r\n") as out_f:
        out_f.write("\n".join(sql_lines) + "\n")

    print(f"Generated {len(sql_lines) - 2} SQL statements into {args.out}")


if __name__ == "__main__":
    main()
