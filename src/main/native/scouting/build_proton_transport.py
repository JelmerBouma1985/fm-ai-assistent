"""Build the reviewed Proton transport resource; no compiler is needed at runtime.
Usage: python3 src/main/native/scouting/build_proton_transport.py [--cc COMPILER]
Requires MinGW-w64 GCC. Deterministic PE timestamp; no generated EXE is tracked.
"""
import argparse
import hashlib
from pathlib import Path
import subprocess
import tempfile

parser = argparse.ArgumentParser()
parser.add_argument('--cc', default='x86_64-w64-mingw32-gcc')
args = parser.parse_args()
source = Path(__file__).with_name('proton_transport.c')
with tempfile.TemporaryDirectory() as directory:
    binary = Path(directory) / 'proton-transport.exe'
    subprocess.run([args.cc, '-std=c11', '-Os', '-Wall', '-Wextra', '-Werror', '-s',
                    '-static', '-Wl,--no-insert-timestamp', '-o', str(binary), str(source), '-luser32'], check=True)
    image = binary.read_bytes()
    assert 0 < len(image) <= 262144
resource = source.parents[2] / 'resources/native/scouting/proton-transport.properties'
resource.write_text('# Rebuild: src/main/native/scouting/build_proton_transport.py\n'
                    + 'sourceSha256=' + hashlib.sha256(source.read_bytes().replace(b'\r\n', b'\n')).hexdigest() + '\n'
                    + 'imageSha256=' + hashlib.sha256(image).hexdigest() + '\n'
                    + 'image=' + image.hex() + '\n', encoding='ascii')
print(f'{len(image)} bytes: {resource}')
