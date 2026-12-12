#!/usr/bin/env python3
"""Génère les catalogues compacts embarqués dans l'application (app/src/main/assets).

Source : paquet npm `d3-celestial` (licence BSD-3, Olaf Frohn) qui agrège
Hipparcos/Yale (étoiles), OpenNGC (ciel profond, CC-BY-SA 4.0) et les lignes
de constellations de Stellarium-like.

Usage : python3 tools/build_catalog.py <dossier d3-celestial/data> <dossier assets>
"""
import json, sys, os

src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
load = lambda f: json.load(open(os.path.join(src, f), encoding="utf-8"))
ra360 = lambda x: round(x % 360.0, 4)


def num(v, default=None):
    try:
        return float(v)
    except (TypeError, ValueError):
        return default


# ---- Étoiles (mag <= 6) -------------------------------------------------
names = load("starnames.json")
stars = load("stars.6.json")["features"]
FR_FIX = {}  # (noms usuels : on garde les noms IAU)
rows = []
for f in stars:
    p, hip = f["properties"], str(f["id"])
    nm = names.get(hip, {})
    ra, dec = f["geometry"]["coordinates"]
    bv = num(p.get("bv"), 0.6)
    rows.append((hip, ra360(ra), round(dec, 4), p["mag"], bv, nm.get("name", ""), nm.get("bayer", ""), nm.get("c", "")))
rows.sort(key=lambda r: r[3])
with open(os.path.join(out, "stars.csv"), "w", encoding="utf-8") as fh:
    fh.write("hip,ra,dec,mag,bv,name,bayer,con\n")
    for r in rows:
        fh.write(",".join(str(x) for x in r) + "\n")
print("stars", len(rows), "named", sum(1 for r in rows if r[5]))

# ---- Constellations -----------------------------------------------------
cons = load("constellations.json")["features"]
with open(os.path.join(out, "constellations.csv"), "w", encoding="utf-8") as fh:
    fh.write("abbr,fr,la,gen,ra,dec\n")
    for f in cons:
        p = f["properties"]
        ra, dec = f["geometry"]["coordinates"]
        fh.write(",".join([f["id"], p["fr"], p["la"], p.get("gen", ""), str(ra360(ra)), str(round(dec, 3))]) + "\n")
lines = load("constellations.lines.json")["features"]
n = 0
with open(os.path.join(out, "constellation_lines.txt"), "w", encoding="utf-8") as fh:
    for f in lines:
        for poly in f["geometry"]["coordinates"]:
            pts = ";".join(f"{ra360(a)},{round(b, 3)}" for a, b in poly)
            fh.write(f["id"] + "|" + pts + "\n")
            n += 1
print("constellations", len(cons), "polylines", n)

# ---- Ciel profond -------------------------------------------------------
dnames = load("dsonames.json")
KEEP = {"g", "gg", "s", "d", "oc", "gc", "pn", "en", "rn", "snr", "sfr", "e", "s0", "i", "sd", "dn", "bn"}
big_gal = {"g", "s", "d", "e", "s0", "i", "sd", "gg"}
rows, seen = [], set()
for f in load("dsos.14.json")["features"]:
    p, oid = f["properties"], f["id"]
    t = p["type"]
    if t not in KEEP:
        continue
    nm = dnames.get(oid, {})
    mag = num(p.get("mag"))
    if mag is not None and (mag <= 0.0 and not str(oid).startswith("M ") or mag >= 90):
        mag = None
    desig = p.get("desig", "")
    messier = desig.startswith("M ") and desig[2:].isdigit()
    named = bool(nm.get("name"))
    limit = 11.0 if t in big_gal else 10.0
    ok = messier or (named and t not in ("dn", "bn")) or (mag is not None and mag <= limit and t not in ("dn", "bn"))
    if t in ("dn", "bn"):
        ok = named
    if not ok:
        continue
    dim = str(p.get("dim", "") or "")
    parts = dim.lower().split("x")
    major = num(parts[0], 0.0)
    minor = num(parts[1], major) if len(parts) > 1 else major
    ra, dec = f["geometry"]["coordinates"]
    key = (round(ra, 2), round(dec, 2))
    if key in seen and not messier:
        continue
    seen.add(key)
    alias = desig if desig and desig != oid else ""
    rows.append((oid, alias, nm.get("name", ""), nm.get("fr", ""), t,
                 "" if mag is None else mag, ra360(ra), round(dec, 4), major, minor))
rows.sort(key=lambda r: (r[5] if r[5] != "" else 99))
with open(os.path.join(out, "dso.csv"), "w", encoding="utf-8") as fh:
    fh.write("id|alias|name_en|name_fr|type|mag|ra|dec|major|minor\n")
    for r in rows:
        fh.write("|".join(str(x) for x in r) + "\n")
print("dso", len(rows), "messier", sum(1 for r in rows if r[1].startswith("M ")))
