#!/usr/bin/env python3
"""
Builds src/main/resources/warsaw.json.gz: the districts of Warsaw, their MSI quarters (outlines) and every named street
with the quarters it runs through. Data from OpenStreetMap (ODbL), read from Geofabrik's extract of the Mazowieckie
voivodeship (the public Overpass servers were too overloaded for these queries when this was written):

    curl -L -o /tmp/mazowieckie.osm.pbf https://download.geofabrik.de/europe/poland/mazowieckie-latest.osm.pbf
    python3 -m venv /tmp/osm-venv && /tmp/osm-venv/bin/pip install osmium
    /tmp/osm-venv/bin/python tools/gazetteer/build_gazetteer.py /tmp/mazowieckie.osm.pbf

Reading the extract takes a few minutes.
"""
import argparse
import gzip
import json
import math
import os
import sys

import osmium
from collections import defaultdict
from datetime import date

WARSAW_RELATION = 336075
CITY_LEVEL = "8"
DISTRICT_LEVEL = "9"
QUARTER_LEVEL = "10"
WANTED_LEVELS = {"6", CITY_LEVEL, "9", QUARTER_LEVEL}
# Outlines are simplified to this tolerance: plenty for "which quarter is this pin in" at a 100 m margin
SIMPLIFY_METERS = 8
COORDINATE_DECIMALS = 5
METERS_PER_DEGREE_LAT = 111_320
STREET_HIGHWAYS = "motorway|trunk|primary|secondary|tertiary|unclassified|residential|living_street|pedestrian|service|road"
OUTPUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "warsaw.json.gz")

STREET_HIGHWAY_SET = set(STREET_HIGHWAYS.split("|"))
# Streets outside this box (the rest of the voivodeship) are not even looked at
WARSAW_BOX = (52.09, 20.84, 52.37, 21.28)


def read_extract(path):
    """Boundary relations of levels 6-10 with their member ways' geometry, and named street ways with their nodes."""
    relations = {}
    for relation in osmium.FileProcessor(path, osmium.osm.RELATION):
        tags = relation.tags
        if tags.get("boundary") == "administrative" and tags.get("admin_level") in WANTED_LEVELS and "name" in tags:
            relations[relation.id] = {
                "id": relation.id,
                "tags": {"name": tags["name"], "admin_level": tags["admin_level"]},
                "members": [{"type": "way", "ref": m.ref, "role": m.role} for m in relation.members if m.type == "w"],
            }
    member_ways = {m["ref"] for r in relations.values() for m in r["members"]}
    print(f"  {len(relations)} boundary relations, {len(member_ways)} member ways", flush=True)
    geometries = {}
    streets = []
    for way in osmium.FileProcessor(path, osmium.osm.WAY | osmium.osm.NODE).with_locations():
        if not way.is_way():
            continue
        tags = way.tags
        is_street = "name" in tags and (tags.get("highway") in STREET_HIGHWAY_SET or tags.get("place") == "square")
        if way.id not in member_ways and not is_street:
            continue
        points = [(n.lat, n.lon) for n in way.nodes if n.location.valid()]
        if not points:
            continue
        if way.id not in member_ways and not in_box(WARSAW_BOX, *points[0]):
            continue
        if way.id in member_ways:
            geometries[way.id] = points
        if is_street:
            streets.append({"name": tags["name"], "lat": sum(p[0] for p in points) / len(points),
                            "lon": sum(p[1] for p in points) / len(points)})
    for relation in relations.values():
        for member in relation["members"]:
            member["geometry"] = [{"lat": lat, "lon": lon} for lat, lon in geometries.get(member["ref"], [])]
    return list(relations.values()), streets


def rings_of(relation):
    """Joins the outer member ways of a boundary relation into closed rings of (lat, lon)."""
    segments = [[(p["lat"], p["lon"]) for p in member["geometry"]]
                for member in relation.get("members", [])
                if member["type"] == "way" and member.get("role") in ("outer", "") and member.get("geometry")]
    rings = []
    while segments:
        ring = segments.pop(0)
        changed = True
        while ring[0] != ring[-1] and changed:
            changed = False
            for i, segment in enumerate(segments):
                if segment[0] == ring[-1]:
                    ring += segment[1:]
                elif segment[-1] == ring[-1]:
                    ring += segment[-2::-1]
                elif segment[-1] == ring[0]:
                    ring = segment[:-1] + ring
                elif segment[0] == ring[0]:
                    ring = segment[:0:-1] + ring
                else:
                    continue
                segments.pop(i)
                changed = True
                break
        if len(ring) >= 4:
            rings.append(ring)
    return rings


def in_box(box, lat, lon):
    return box[0] <= lat <= box[2] and box[1] <= lon <= box[3]


def box_of(rings):
    lats = [p[0] for ring in rings for p in ring]
    lons = [p[1] for ring in rings for p in ring]
    return min(lats), min(lons), max(lats), max(lons)


def contains(ring, lat, lon):
    inside = False
    j = len(ring) - 1
    for i in range(len(ring)):
        lat_i, lon_i = ring[i]
        lat_j, lon_j = ring[j]
        if (lat_i > lat) != (lat_j > lat) and lon < (lon_j - lon_i) * (lat - lat_i) / (lat_j - lat_i) + lon_i:
            inside = not inside
        j = i
    return inside


def in_rings(rings, lat, lon):
    return any(contains(ring, lat, lon) for ring in rings)


def in_area(area, lat, lon):
    """Point in a district or quarter entry, its bounding box checked first."""
    return in_box(area["box"], lat, lon) and in_rings(area["rings"], lat, lon)


def ring_area(ring):
    return abs(sum(a[1] * b[0] - b[1] * a[0] for a, b in zip(ring, ring[1:] + ring[:1]))) / 2


def centroid(ring):
    lats = [p[0] for p in ring]
    lons = [p[1] for p in ring]
    return sum(lats) / len(lats), sum(lons) / len(lons)


def interior_point(rings):
    """A point inside the largest ring: its vertex average when that is inside, else a scan along its middle latitude."""
    ring = max(rings, key=ring_area)
    lat, lon = centroid(ring)
    if contains(ring, lat, lon):
        return lat, lon
    crossings = sorted(lon_i + (lat - lat_i) * (lon_j - lon_i) / (lat_j - lat_i)
                       for (lat_i, lon_i), (lat_j, lon_j) in zip(ring, ring[1:] + ring[:1])
                       if (lat_i > lat) != (lat_j > lat))
    return lat, (crossings[0] + crossings[1]) / 2


def simplify(points, tolerance_meters):
    """Douglas-Peucker on a flat projection."""
    if len(points) < 4:
        return points
    lat0 = points[0][0]
    meters_per_degree_lon = METERS_PER_DEGREE_LAT * math.cos(math.radians(lat0))

    def xy(p):
        return p[1] * meters_per_degree_lon, p[0] * METERS_PER_DEGREE_LAT

    keep = [False] * len(points)
    keep[0] = keep[-1] = True
    stack = [(0, len(points) - 1)]
    while stack:
        start, end = stack.pop()
        ax, ay = xy(points[start])
        bx, by = xy(points[end])
        dx, dy = bx - ax, by - ay
        length = math.hypot(dx, dy)
        farthest, index = 0.0, None
        for i in range(start + 1, end):
            px, py = xy(points[i])
            distance = abs(dy * (px - ax) - dx * (py - ay)) / length if length else math.hypot(px - ax, py - ay)
            if distance > farthest:
                farthest, index = distance, i
        if index is not None and farthest > tolerance_meters:
            keep[index] = True
            stack += [(start, index), (index, end)]
    return [p for p, k in zip(points, keep) if k]


def rounded(rings):
    return [[[round(lat, COORDINATE_DECIMALS), round(lon, COORDINATE_DECIMALS)] for lat, lon in simplify(ring, SIMPLIFY_METERS)]
            for ring in rings]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("pbf", help="Geofabrik extract of Mazowieckie (.osm.pbf)")
    args = parser.parse_args()

    print("Reading the extract…", flush=True)
    boundaries, streets = read_extract(args.pbf)
    warsaw = next((r for r in boundaries if r["id"] == WARSAW_RELATION), None)
    if warsaw is None:
        raise SystemExit(f"relation {WARSAW_RELATION} (Warszawa) not in the extract")
    warsaw_rings = rings_of(warsaw)
    districts = []
    quarters = []
    for relation in boundaries:
        tags = relation["tags"]
        if tags["admin_level"] not in (DISTRICT_LEVEL, QUARTER_LEVEL):
            continue
        rings = rings_of(relation)
        if not rings:
            print(f"  skipped relation {relation['id']} {tags['name']}: no outline", file=sys.stderr)
            continue
        if not in_rings(warsaw_rings, *interior_point(rings)):
            continue
        entry = {"id": relation["id"], "name": tags["name"], "rings": rings, "box": box_of(rings)}
        (districts if tags["admin_level"] == DISTRICT_LEVEL else quarters).append(entry)
    print(f"  {len(districts)} districts, {len(quarters)} quarters", flush=True)
    # Containment tests on simplified outlines: thousands of streets against ~150 quarters
    for area in districts + quarters:
        area["rings"] = [simplify(ring, SIMPLIFY_METERS) for ring in area["rings"]]

    for quarter in quarters:
        lat, lon = interior_point(quarter["rings"])
        quarter["district"] = next((d["name"] for d in districts if in_area(d, lat, lon)), None)
        if quarter["district"] is None:
            print(f"  quarter {quarter['name']} lies in no district", file=sys.stderr)

    print("Streets…", flush=True)
    by_name = defaultdict(lambda: defaultdict(list))
    for street in streets:
        lat, lon = street["lat"], street["lon"]
        quarter = next((q for q in quarters if in_area(q, lat, lon)), None)
        if quarter is None:
            district = next((d["name"] for d in districts if in_area(d, lat, lon)), None)
            if district is None:
                continue
            key = (district, None)
        else:
            key = (quarter["district"], quarter["name"])
        by_name[street["name"]][key].append((lat, lon))

    street_list = []
    for name in sorted(by_name):
        places = []
        for (district, quarter), points in sorted(by_name[name].items(), key=lambda item: (item[0][0] or "", item[0][1] or "")):
            places.append({
                "district": district,
                "quarter": quarter,
                "lat": round(sum(p[0] for p in points) / len(points), COORDINATE_DECIMALS),
                "lon": round(sum(p[1] for p in points) / len(points), COORDINATE_DECIMALS),
            })
        street_list.append({"name": name, "places": places})
    print(f"  {len(street_list)} street names", flush=True)

    result = {
        "source": f"OpenStreetMap (ODbL), Geofabrik extract of Mazowieckie, relation {WARSAW_RELATION} (Warszawa): "
                  f"administrative boundaries level {DISTRICT_LEVEL} (districts) and {QUARTER_LEVEL} (MSI quarters), "
                  f"named highways and squares; built {date.today().isoformat()} by tools/gazetteer/build_gazetteer.py",
        "districts": [{
            "name": district["name"],
            "osmId": district["id"],
            "rings": rounded(district["rings"]),
            "quarters": [{"name": q["name"], "osmId": q["id"], "rings": rounded(q["rings"])}
                         for q in sorted(quarters, key=lambda q: q["name"]) if q["district"] == district["name"]],
        } for district in sorted(districts, key=lambda d: d["name"])],
        "streets": street_list,
    }
    with gzip.open(OUTPUT, "wt", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, separators=(",", ":"))
    print(f"Written {os.path.normpath(OUTPUT)} ({os.path.getsize(OUTPUT) // 1024} KB)")


if __name__ == "__main__":
    main()
