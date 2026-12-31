#!/usr/bin/env python3
"""Fetch MapLibre's debug symbols for the exact map library inside a built app.

The library ships stripped, so Gradle has no symbols to add to the bundle. MapLibre publishes them
beside each release, once per renderer. The build ID in each library picks the right set, and every
processor type must match before a zip is written. No third-party Python dependencies.
"""
from __future__ import annotations

import argparse
import hashlib
import http.client
import json
import os
from pathlib import Path
import re
import struct
import sys
import tarfile
import time
import urllib.request
import zipfile
import zlib

ROOT = Path(__file__).resolve().parents[2]
CATALOG = ROOT / 'gradle/libs.versions.toml'
RELEASE_API = 'https://api.github.com/repos/maplibre/maplibre-native/releases/tags/android-v'
DOWNLOADS = 'https://github.com/maplibre/maplibre-native/releases/download/'
LIBRARY = re.compile(r'(?:^|/)lib/([^/]+)/libmaplibre\.so$')
SYMBOLS = re.compile(r'^debug-symbols-maplibre-android-(\w+)-release-android-v')
# Tried in this order. A wrong one costs only the first megabyte or so.
RENDERERS = ['vulkan', 'opengl', 'multiBackend']
HEAD = 1 << 20
RETRYABLE = (OSError, EOFError, http.client.HTTPException, tarfile.TarError, zlib.error)


class SymbolsError(Exception):
    """The symbols are missing or do not belong to this build."""


def build_id(head: bytes) -> str | None:
    """The GNU build ID from the start of a little-endian ELF file."""
    if head[:4] != b'\x7fELF':
        return None
    wide = head[4] == 2
    table = struct.unpack_from('<Q', head, 32)[0] if wide else struct.unpack_from('<I', head, 28)[0]
    size, count = struct.unpack_from('<HH', head, 54 if wide else 42)
    for index in range(count):
        at = table + index * size
        if struct.unpack_from('<I', head, at)[0] != 4:  # PT_NOTE
            continue
        if wide:
            start, length, align = (struct.unpack_from('<Q', head, at + field)[0] for field in (8, 32, 48))
        else:
            start, length, align = (struct.unpack_from('<I', head, at + field)[0] for field in (4, 16, 28))
        pad = 8 if align == 8 else 4
        end = min(start + length, len(head))
        while start + 12 <= end:
            name_size, value_size, kind = struct.unpack_from('<III', head, start)
            name = start + 12
            value = start + (12 + name_size + pad - 1) // pad * pad
            if kind == 3 and head[name:name + name_size] == b'GNU\0':
                return head[value:value + value_size].hex()
            start = value + (value_size + pad - 1) // pad * pad
    return None


def app_build_ids(app: Path) -> dict[str, str]:
    """Processor type to build ID, for the map library inside an AAB or APK."""
    ids = {}
    with zipfile.ZipFile(app) as archive:
        for name in archive.namelist():
            match = LIBRARY.search(name)
            if match:
                with archive.open(name) as library:
                    found = build_id(library.read(HEAD))
                if found is None:
                    raise SymbolsError(f'{name} has no build ID')
                ids[match.group(1)] = found
    if not ids:
        raise SymbolsError(f'No libmaplibre.so in {app}')
    return ids


def maplibre_version(catalog: str) -> str:
    match = re.search(r'^maplibre\s*=\s*"([^"]+)"', catalog, re.M)
    if match is None:
        raise SymbolsError('No maplibre version in the version catalog')
    return match.group(1)


def fetch(url: str, token: str | None = None):
    headers = {'User-Agent': 'release-build'}
    if token:
        headers['Authorization'] = f'Bearer {token}'
    return urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=60)


def release_assets(version: str, opener=fetch) -> list[dict]:
    """MapLibre's release symbol files for one version, likeliest renderer first."""
    # The token is only for the API's rate limit. Downloads redirect to another host, so never there.
    with opener(RELEASE_API + version, os.environ.get('GITHUB_TOKEN')) as response:
        assets = json.load(response)['assets']
    found = []
    for asset in assets:
        match = SYMBOLS.match(asset['name'])
        if match and asset['browser_download_url'].startswith(DOWNLOADS):
            rank = RENDERERS.index(match.group(1)) if match.group(1) in RENDERERS else len(RENDERERS)
            found.append((rank, asset['name'], asset))
    return [asset for _, _, asset in sorted(found, key=lambda item: item[:2])]


class HashingReader:
    def __init__(self, stream):
        self.stream = stream
        self.digest = hashlib.sha256()

    def read(self, size: int = -1) -> bytes:
        data = self.stream.read(size)
        self.digest.update(data)
        return data


def write_symbols(asset: dict, wanted: dict[str, str], output: Path, opener=fetch) -> bool:
    """Write the zip Play accepts. False when this file is for another renderer."""
    part = output.with_name(output.name + '.part')
    written = set()
    try:
        with opener(asset['browser_download_url']) as response:
            reader = HashingReader(response)
            with tarfile.open(fileobj=reader, mode='r|gz') as archive, \
                    zipfile.ZipFile(part, 'w', zipfile.ZIP_DEFLATED) as symbols:
                for member in archive:
                    match = re.search(r'(?:^|/)([^/]+)/libmaplibre\.so$', member.name)
                    if not member.isfile() or match is None or match.group(1) not in wanted:
                        continue
                    abi = match.group(1)
                    library = archive.extractfile(member)
                    head = library.read(HEAD)
                    if build_id(head) != wanted[abi]:
                        if written:
                            raise SymbolsError(f"{asset['name']} matches only some processor types")
                        return False
                    with symbols.open(f'{abi}/libmaplibre.so', 'w', force_zip64=True) as target:
                        while head:
                            target.write(head)
                            head = library.read(HEAD)
                    written.add(abi)
            while reader.read(HEAD):
                pass
        expected = asset.get('digest')
        if expected and expected != f'sha256:{reader.digest.hexdigest()}':
            raise OSError(f"{asset['name']} does not match its published checksum")
        missing = set(wanted) - written
        if missing:
            raise SymbolsError(f"{asset['name']} has no symbols for {', '.join(sorted(missing))}")
        part.replace(output)
        return True
    finally:
        part.unlink(missing_ok=True)


def find_symbols(app: Path, version: str, output: Path, opener=fetch) -> str:
    wanted = app_build_ids(app)
    for asset in release_assets(version, opener):
        if write_symbols(asset, wanted, output, opener):
            return asset['name']
    raise SymbolsError(f'No MapLibre {version} symbols match the library in {app.name}')


def with_retries(action, attempts: int = 3, pause=time.sleep):
    for attempt in range(1, attempts + 1):
        try:
            return action()
        except RETRYABLE as error:
            if attempt == attempts:
                raise SymbolsError(f'Download failed {attempts} times: {error}') from error
            print(f'Attempt {attempt} failed: {error}', file=sys.stderr)
            pause(5 * attempt)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument('--app', type=Path, required=True, help='the built AAB or APK')
    parser.add_argument('--output', type=Path, required=True, help='the zip to write')
    options = parser.parse_args()
    if not options.app.is_file():
        raise SystemExit(f'No such app: {options.app}')
    try:
        version = maplibre_version(CATALOG.read_text())
        options.output.parent.mkdir(parents=True, exist_ok=True)
        source = with_retries(lambda: find_symbols(options.app, version, options.output))
    except SymbolsError as error:
        raise SystemExit(str(error))
    print(f'Wrote {options.output} ({options.output.stat().st_size / 1e6:.0f} MB) from {source}')


if __name__ == '__main__':
    main()
