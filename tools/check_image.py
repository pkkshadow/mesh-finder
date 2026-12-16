"""Check an ESP32-S3 factory image without accessing a serial device."""
from pathlib import Path
from hashlib import sha256
import struct
import sys

build = Path('.pio/build/stock_v3')
path = Path(sys.argv[1]) if len(sys.argv)>1 else build/'firmware.factory.bin'
image = path.read_bytes()

def check(offset, limit):
    assert image[offset] == 0xe9 and image[offset+12:offset+14]==b'\x09\0'
    assert image[offset+23]==1
    pos = offset+24
    for _ in range(image[offset+1]):
        pos += 8+struct.unpack_from('<I',image,pos+4)[0]
    pos = (pos+16) & ~15
    assert pos+32<=limit and sha256(image[offset:pos]).digest()==image[pos:pos+32]
    return pos+32

check(0,0x8000)
assert struct.unpack_from('<HBBII',image,0x8040)==(0x50aa,0,16,0x10000,0x330000)
assert check(0x10000,0x340000)==len(image)
assert image[0x9000:0xe000]==b'\xff'*0x5000
assert b'Mesh Finder stock v1.3-settings2' in image and b'SAMPLEONLY' not in image
if len(sys.argv)==1:
    assert image[0x10000:]==(build/'firmware.bin').read_bytes()
print(sha256(image).hexdigest(),path.name)
