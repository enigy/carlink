"""python3 tools/state_boundaries.py cb_2024_us_state_500k.zip > app/src/main/res/raw/us_states.bin

Source https://www2.census.gov/geo/tiger/GENZ2024/shp/cb_2024_us_state_500k.zip
Retain closed rings including holes at 1e-5 degree precision. No network at runtime.
"""
import struct
import sys
import zipfile

with zipfile.ZipFile(sys.argv[1]) as archive:
    shp = archive.read("cb_2024_us_state_500k.shp")
    dbf = archive.read("cb_2024_us_state_500k.dbf")
count, start, stride = struct.unpack_from("<IHH", dbf, 4)
offset = 1
for i in range(32, start - 1, 32):
    if dbf[i:i+6] == b"STUSPS":
        break
    offset += dbf[i+16]
else:
    raise ValueError("missing postal abbreviation")
pos = 100
states = {}
for i in range(count):
    at = start + i * stride + offset
    code = dbf[at:at+2]
    length = struct.unpack_from(">i", shp, pos+4)[0] * 2
    body = shp[pos+8:pos+8+length]
    pos += length + 8
    if code in (b"DC", b"AS", b"GU", b"MP", b"PR", b"VI"):
        continue
    assert body[:4] == b"\x05\0\0\0"
    parts, points = struct.unpack_from("<ii", body, 36)
    indexes = struct.unpack_from(f"<{parts}i", body, 44) + (points,)
    coords = [round(x*100000) for x in struct.unpack_from(f"<{points*2}d", body, 44+parts*4)]
    states[code] = [coords[2*a:2*b] for a,b in zip(indexes,indexes[1:])]
assert len(states) == 50
out = sys.stdout.buffer
for code, rings in sorted(states.items()):
    out.write(struct.pack(">2si", code, len(rings)))
    for ring in rings:
        out.write(struct.pack(f">{len(ring)+1}i", len(ring), *ring))
