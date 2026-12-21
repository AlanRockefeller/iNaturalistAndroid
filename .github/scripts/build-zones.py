"""Generate the land index with Python 3.14 and Shapely 2.1.2."""
import hashlib
import json
import math
from pathlib import Path
import struct
import sys
import zipfile

from shapely.geometry import box, shape

source = Path(sys.argv[1])
if hashlib.sha256(source.read_bytes()).hexdigest() != "2d160501c844d382233f30b0cd0db2533fe17f93a118a3d38959fe73e3ac20c3":
    sys.exit("Unexpected timezone-boundary-builder archive")
features = json.loads(zipfile.ZipFile(source).read("combined.json"))["features"]
cells = [bytearray() for _ in range(360 * 180)]
names = []


def polygons(geometry):
    if geometry.is_empty:
        return
    if geometry.geom_type == "Polygon":
        yield geometry
    elif hasattr(geometry, "geoms"):
        for part in geometry.geoms:
            yield from polygons(part)


for feature in features:
    zone = len(names)
    names.append(feature["properties"]["tzid"])
    for polygon in polygons(shape(feature["geometry"])):
        polygon = polygon.simplify(0.0005)
        west, south, east, north = polygon.bounds
        for y in range(math.floor(south), math.ceil(north)):
            for x in range(math.floor(west), math.ceil(east)):
                cell = cells[(y + 90) * 360 + x + 180]
                for part in polygons(polygon.intersection(box(x, y, x+1, y+1))):
                    cell.extend(struct.pack(">HH", zone, len(part.interiors)+1))
                    for ring in [part.exterior, *part.interiors]:
                        cell.extend(struct.pack(">I", len(ring.coords)))
                        for lon, lat in ring.coords:
                            cell.extend(struct.pack(">HH", round((lon-x)*65535), round((lat-y)*65535)))

with open("iNaturalist/src/main/assets/zones.tzb", "wb") as out:
    out.write(struct.pack(">H", len(names)))
    for name in names:
        out.write(struct.pack(">H", len(name)) + name.encode("ascii"))
    offset = out.tell() + 4 * (len(cells)+1)
    for cell in cells:
        out.write(struct.pack(">I", offset))
        offset += len(cell)
    out.write(struct.pack(">I", offset))
    out.writelines(cells)
