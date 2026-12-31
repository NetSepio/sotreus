"""The release's map symbols must belong to the library that ships, or not be attached at all."""
import hashlib
import importlib.util
import io
import json
import struct
import tarfile
import tempfile
import unittest
import unittest.mock
import zipfile
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / 'release/map_symbols.py'
spec = importlib.util.spec_from_file_location('map_symbols', SCRIPT)
map_symbols = importlib.util.module_from_spec(spec)
spec.loader.exec_module(map_symbols)

ABIS = ['arm64-v8a', 'armeabi-v7a', 'x86_64']


def note(kind, name, value, pad):
    fill = lambda data: data + b'\0' * (-len(data) % pad)
    return fill(struct.pack('<III', len(name), len(value), kind) + name) + fill(value)


def elf(identity, wide=True, pad=4, body=b''):
    # A property note first, as x86_64 libraries have, so the build ID is not simply the first note.
    notes = note(5, b'GNU\0', b'\1' * 16, pad) + note(3, b'GNU\0', identity, pad)
    header = bytearray(64 if wide else 52)
    header[:6] = b'\x7fELF' + bytes([2 if wide else 1, 1])
    start = len(header)
    if wide:
        struct.pack_into('<Q', header, 32, start)
        struct.pack_into('<HH', header, 54, 56, 2)
        load = struct.pack('<IIQQQQQQ', 1, 0, 0, 0, 0, 0, 0, 4096)
        found = struct.pack('<IIQQQQQQ', 4, 0, start + 112, 0, 0, len(notes), len(notes), pad)
    else:
        struct.pack_into('<I', header, 28, start)
        struct.pack_into('<HH', header, 42, 32, 2)
        load = struct.pack('<IIIIIIII', 1, 0, 0, 0, 0, 0, 0, 4096)
        found = struct.pack('<IIIIIIII', 4, start + 64, 0, 0, len(notes), len(notes), 0, pad)
    return bytes(header) + load + found + notes + body


def library(abi, build, body=b''):
    return elf(hashlib.sha1(f'{abi} {build}'.encode()).digest(), wide='64' in abi, body=body)


def tarball(build, abis=ABIS, builds=None):
    data = io.BytesIO()
    with tarfile.open(fileobj=data, mode='w:gz') as archive:
        for abi in abis:
            content = library(abi, (builds or {}).get(abi, build), b'symbols' * 300_000)
            info = tarfile.TarInfo(f'./{abi}/libmaplibre.so')
            info.size = len(content)
            archive.addfile(info, io.BytesIO(content))
    return data.getvalue()


class FakeGitHub:
    def __init__(self, files, broken=0, digests=None):
        self.files = files
        self.broken = broken
        self.digests = digests or {}
        self.opened = []
        self.tokens = {}

    def __call__(self, url, token=None):
        self.tokens[url] = token
        if url.startswith(map_symbols.RELEASE_API):
            return io.BytesIO(json.dumps({'assets': [self.asset(name) for name in self.files]}).encode())
        name = url.rsplit('/', 1)[1]
        self.opened.append(name)
        if self.broken:
            self.broken -= 1
            return io.BytesIO(self.files[name][:-2_000])
        return io.BytesIO(self.files[name])

    def asset(self, name):
        digest = self.digests.get(name, hashlib.sha256(self.files[name]).hexdigest())
        return {'name': name, 'browser_download_url': map_symbols.DOWNLOADS + 'v/' + name, 'digest': 'sha256:' + digest}


def symbols_name(renderer, kind='release'):
    return f'debug-symbols-maplibre-android-{renderer}-{kind}-android-v9.9.9.tar.gz'


class MapSymbolsTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.output = self.folder / 'symbols.zip'
        self.app = self.folder / 'app.aab'
        with zipfile.ZipFile(self.app, 'w') as bundle:
            for abi in ABIS:
                bundle.writestr(f'base/lib/{abi}/libmaplibre.so', library(abi, 'shipped'))
                bundle.writestr(f'base/lib/{abi}/libother.so', b'not this one')

    def find(self, github):
        return map_symbols.with_retries(
            lambda: map_symbols.find_symbols(self.app, '9.9.9', self.output, github), pause=lambda _: None)

    def assertNothingWritten(self):
        self.assertEqual(['app.aab'], sorted(path.name for path in self.folder.iterdir()))

    def test_reads_build_ids_from_both_elf_sizes_and_note_alignments(self):
        for wide in (True, False):
            for pad in (4, 8):
                self.assertEqual('ab' * 20, map_symbols.build_id(elf(b'\xab' * 20, wide, pad)))
        self.assertIsNone(map_symbols.build_id(b'PK\3\4 not a library'))

    def test_writes_every_processor_type_in_the_layout_play_reads(self):
        self.assertEqual(symbols_name('vulkan'), self.find(FakeGitHub({symbols_name('vulkan'): tarball('shipped')})))
        with zipfile.ZipFile(self.output) as symbols:
            self.assertIsNone(symbols.testzip())
            self.assertEqual([f'{abi}/libmaplibre.so' for abi in ABIS], symbols.namelist())
            for abi in ABIS:
                self.assertEqual(library(abi, 'shipped', b'symbols' * 300_000), symbols.read(f'{abi}/libmaplibre.so'))

    def test_moves_on_to_the_renderer_the_app_uses_and_ignores_debug_builds(self):
        github = FakeGitHub({
            symbols_name('opengl', 'debug'): tarball('shipped'),
            symbols_name('opengl'): tarball('shipped'),
            symbols_name('vulkan'): tarball('another'),
        })
        self.assertEqual(symbols_name('opengl'), self.find(github))
        self.assertEqual([symbols_name('vulkan'), symbols_name('opengl')], github.opened)

    def test_refuses_symbols_from_another_build(self):
        with self.assertRaisesRegex(map_symbols.SymbolsError, 'No MapLibre 9.9.9 symbols match'):
            self.find(FakeGitHub({symbols_name('vulkan'): tarball('another')}))
        self.assertNothingWritten()

    def test_refuses_a_partial_match(self):
        with self.assertRaisesRegex(map_symbols.SymbolsError, 'only some processor types'):
            self.find(FakeGitHub({symbols_name('vulkan'): tarball('shipped', builds={'x86_64': 'another'})}))
        with self.assertRaisesRegex(map_symbols.SymbolsError, 'no symbols for x86_64'):
            self.find(FakeGitHub({symbols_name('vulkan'): tarball('shipped', abis=ABIS[:2])}))
        self.assertNothingWritten()

    def test_retries_a_cut_off_download_then_gives_up(self):
        github = FakeGitHub({symbols_name('vulkan'): tarball('shipped')}, broken=2)
        self.find(github)
        self.assertEqual(3, len(github.opened))
        self.output.unlink()
        with self.assertRaisesRegex(map_symbols.SymbolsError, 'failed 3 times'):
            self.find(FakeGitHub({symbols_name('vulkan'): tarball('shipped')}, broken=3))
        self.assertNothingWritten()

    def test_refuses_a_wrong_checksum(self):
        name = symbols_name('vulkan')
        with self.assertRaisesRegex(map_symbols.SymbolsError, 'published checksum'):
            self.find(FakeGitHub({name: tarball('shipped')}, digests={name: '0' * 64}))
        self.assertNothingWritten()

    def test_sends_the_token_to_the_api_only(self):
        github = FakeGitHub({symbols_name('vulkan'): tarball('shipped')})
        with unittest.mock.patch.dict('os.environ', {'GITHUB_TOKEN': 'token'}):
            self.find(github)
        self.assertEqual(['token', None], [github.tokens[url] for url in sorted(github.tokens)])

    def test_reads_the_version_the_app_builds_with(self):
        self.assertRegex(map_symbols.maplibre_version(map_symbols.CATALOG.read_text()), r'^\d+\.\d+\.\d+')


if __name__ == '__main__':
    unittest.main()
