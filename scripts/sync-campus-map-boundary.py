#!/usr/bin/env python3
"""Regenerate the API selection boundary from the Android map's source assets."""

import argparse
import hashlib
import json
from pathlib import Path


ASSET_NAMES = (
    "konkuk_campus_boundary.json",
    "konkuk_buildings_full_coordinates.json",
    "konkuk_path_coordinate.json",
)


def convex_hull(points):
    points = sorted(set(map(tuple, points)))

    def cross(origin, first, second):
        return ((first[0] - origin[0]) * (second[1] - origin[1])
                - (first[1] - origin[1]) * (second[0] - origin[0]))

    def half_hull(ordered_points):
        result = []
        for point in ordered_points:
            while len(result) >= 2 and cross(result[-2], result[-1], point) <= 0:
                result.pop()
            result.append(point)
        return result[:-1]

    return half_hull(points) + half_hull(reversed(points))


def generate_boundary(assets):
    raw_assets = [(assets / name).read_bytes() for name in ASSET_NAMES]
    boundary, buildings, paths = [json.loads(raw) for raw in raw_assets]
    points = boundary["features"][0]["geometry"]["coordinates"][0]
    points = points + [point for building in buildings["buildings"] for point in building["coordinate"][0]]
    # CampusJsonRepository.loadPaths omits paths with fewer than two coordinates.
    points = points + [point for path in paths["paths"]
                       if len(path["coordinate"]) >= 2 for point in path["coordinate"]]
    hull = convex_hull(points)
    if len(hull) < 3:
        raise ValueError("The map boundary must contain at least three hull vertices")
    # Use Kotlin sumOf's ordered additions (Python's float sum changed in 3.12).
    center_lng = 0.0
    center_lat = 0.0
    for longitude, latitude in hull:
        center_lng += longitude
        center_lat += latitude
    center_lng /= len(hull)
    center_lat /= len(hull)
    ring = [[center_lng + (lng - center_lng) * 1.04,
             center_lat + (lat - center_lat) * 1.04] for lng, lat in hull]
    return {
        "type": "FeatureCollection",
        "copyright": boundary["copyright"],
        "description": (
            "Selectable map boundary matching the black outline drawn by the mobile campus map. "
            "The API additionally accepts the original geographic boundary in konkuk_campus_boundary.json "
            "to preserve previously saved locations."
        ),
        "source": {
            "project": "finders-android",
            "assets_directory": "app/src/main/assets",
            "assets_sha256": {
                name: hashlib.sha256(raw).hexdigest() for name, raw in zip(ASSET_NAMES, raw_assets)
            },
            "point_sets": [
                "campus_boundary.features[0].geometry.coordinates[0]",
                "buildings.buildings[*].coordinate[0][*]",
                "paths.paths[*].coordinate[*] where coordinate.size >= 2 (CampusJsonRepository.loadPaths)",
            ],
            "algorithm": (
                "Deduplicate [longitude, latitude] pairs; sort by longitude, then latitude; "
                "monotone-chain convex hull with cross <= 0; expand each hull vertex 1.04 "
                "around the arithmetic mean of unclosed hull vertices; close ring."
            ),
            "android_implementation": "app/src/main/java/com/ku/lostandfound/util/CampusMapGeometry.kt",
            "boundary_tolerance_meters": 0.8,
            "maintenance": (
                "Run python3 scripts/sync-campus-map-boundary.py after Android map asset changes; "
                "use --check to verify synchronization and --android-assets to select another checkout. "
                "Update this generator when the Android boundary algorithm changes."
            ),
        },
        "features": [{
            "type": "Feature",
            "properties": {"name": "건국대학교 캠퍼스맵 선택 경계"},
            "geometry": {"type": "Polygon", "coordinates": [ring + [ring[0]]]},
        }],
    }


def main():
    project = Path(__file__).resolve().parents[1]
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--android-assets", type=Path,
                        default=project.parent / "finders-android/app/src/main/assets")
    parser.add_argument("--check", action="store_true", help="Fail if the generated resource is out of date")
    args = parser.parse_args()
    output = project / "finder-domain/src/main/resources/campus/konkuk_campus_map_boundary.json"
    expected = json.dumps(generate_boundary(args.android_assets), ensure_ascii=False, indent=2) + "\n"
    if args.check:
        if not output.exists() or output.read_text(encoding="utf-8") != expected:
            parser.exit(1, "Campus map boundary is out of date. Regenerate with this script without --check.\n")
        print("Campus map boundary matches Android map assets.")
    else:
        output.write_text(expected, encoding="utf-8")
        print(f"Updated {output}")


if __name__ == "__main__":
    main()
