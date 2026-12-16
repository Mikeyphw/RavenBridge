"""Hosted APK module metadata and actual DEX declaration verification."""
import argparse
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

ENTRY = 'Lio/github/mikeyphw/ravenbridge/module/RavenModule;'
METADATA = {
    'META-INF/xposed/java_init.list': b'io.github.mikeyphw.ravenbridge.module.RavenModule\n',
    'META-INF/xposed/scope.list': b'com.instagram.android\n',
    'META-INF/xposed/module.prop': b'minApiVersion=102\ntargetApiVersion=102\nstaticScope=true\nexceptionMode=protective\nautoHotReload=false\n',
}


def verify_metadata(apk):
    names = apk.namelist()
    if len(names) != len(set(names)):
        raise ValueError('Duplicate APK entries')
    if {n for n in names if n.startswith('META-INF/xposed/') and not n.endswith('/')} != set(METADATA):
        raise ValueError('Unexpected module metadata roster')
    if any(apk.read(n) != value for n, value in METADATA.items()):
        raise ValueError('Incorrect module metadata')
    dex = [n for n in names if re.fullmatch(r'classes(?:[2-9]|[1-9][0-9]+)?\.dex', n)]
    if not dex:
        raise ValueError('Missing DEX')
    return dex


def verify_declarations(descriptors):
    if descriptors.count(ENTRY) != 1:
        raise ValueError('Module entry missing or duplicated in DEX')
    if any(d.startswith(('Lio/github/libxposed/', 'Lde/robv/android/xposed/')) for d in descriptors):
        raise ValueError('Framework implementation bundled in APK')


def main():
    p = argparse.ArgumentParser()
    p.add_argument('apk', type=Path)
    p.add_argument('dexdump', type=Path)
    args = p.parse_args()
    descriptors = []
    with zipfile.ZipFile(args.apk) as apk, tempfile.TemporaryDirectory() as work:
        for name in verify_metadata(apk):
            path = Path(work) / name
            path.write_bytes(apk.read(name))
            output = subprocess.check_output(
                [str(args.dexdump), '-f', str(path)],
                text=True, encoding='utf-8', errors='surrogateescape',
            )
            declarations = re.findall(r"^\s*Class descriptor\s*:\s*'([^']+)'", output, re.MULTILINE)
            if not declarations:
                raise ValueError('DEX declaration output absent')
            descriptors.extend(declarations)
    verify_declarations(descriptors)
    print('RB01 metadata, entry and compile-only isolation verified')


if __name__ == '__main__':
    main()
