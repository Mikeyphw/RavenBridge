"""Install and verify the exact Android SDK inputs on the hosted runner."""
import os
import re
import subprocess
import sys
from pathlib import Path


def ensure_sdk():
    home = os.environ.get('ANDROID_HOME')
    if not home or not Path(home).is_absolute():
        raise ValueError('ANDROID_HOME must name the runner Android SDK directory')
    root = Path(home).resolve(strict=True)
    if not root.is_dir():
        raise ValueError('ANDROID_HOME is not a directory')
    legacy = os.environ.get('ANDROID_SDK_ROOT')
    if legacy and Path(legacy).resolve(strict=True) != root:
        raise ValueError('ANDROID_HOME and ANDROID_SDK_ROOT disagree')
    tools = root / 'cmdline-tools'
    versioned = sorted(
        (p for p in tools.iterdir() if re.fullmatch(r'[0-9]+(?:\.[0-9]+)*', p.name)),
        key=lambda p: tuple(map(int, p.name.split('.'))), reverse=True,
    ) if tools.is_dir() else []
    candidates = [tools / 'latest', *versioned]
    manager = next((p / 'bin/sdkmanager' for p in candidates
                    if (p / 'bin/sdkmanager').is_file()
                    and os.access(p / 'bin/sdkmanager', os.X_OK)), None)
    if manager is None:
        raise ValueError(f'No executable sdkmanager under {tools}')
    print(f'Android SDK manager: {manager}', flush=True)
    subprocess.run([str(manager), f'--sdk_root={root}',
                    'platforms;android-35', 'build-tools;35.0.0'], check=True)
    required = [root / 'platforms/android-35/android.jar',
                root / 'build-tools/35.0.0/aapt',
                root / 'build-tools/35.0.0/apksigner']
    for item in required:
        if not item.is_file() or item.stat().st_size == 0:
            raise ValueError(f'Missing or empty required SDK input: {item}')
    for item in required[1:]:
        if not os.access(item, os.X_OK):
            raise ValueError(f'SDK tool not executable: {item}')
    print('Android SDK inputs verified', flush=True)


if __name__ == '__main__':
    try:
        ensure_sdk()
    except (OSError, ValueError, subprocess.CalledProcessError) as exc:
        print(f'Android SDK setup failed: {exc}', file=sys.stderr)
        sys.exit(1)
