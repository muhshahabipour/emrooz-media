#!/usr/bin/env python3
"""Build without Gradle, using an existing official Android SDK and JDK 17+.

python3 build_local.py --platform /sdk/platforms/android-35 --tools /sdk/build-tools/35.0.0
An existing personal signing key is required and is NOT shipped in the ZIP.
Preserve your own key privately to install updates.
"""
import argparse
import getpass
import os
from pathlib import Path
import re
import shutil
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parent
VERSION_NAME = '0.5.25'
ENROLLMENT_VERSION_CODE = '65'
VERSION_CODE = '66'

def run(*args, env=None):
    subprocess.run([str(a) for a in args], check=True, cwd=ROOT, env=env)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--platform', type=Path, required=True)
    parser.add_argument('--tools', type=Path, required=True)
    parser.add_argument('--ecj', type=Path, help='Optional Eclipse Java compiler JAR for a JRE-only host')
    signing = parser.add_mutually_exclusive_group(required=True)
    signing.add_argument('--keystore', type=Path, help='Existing personal signing key; never generated')
    signing.add_argument('--unsigned', action='store_true', help='Build an aligned APK for offline signing')
    parser.add_argument('--github-repo', default=os.environ.get('ROOZ_GITHUB_REPO', ''),
                        help='Public GitHub Releases repository, as owner/repo')
    parser.add_argument('--allowed-device', default=os.environ.get('ROOZ_ALLOWED_DEVICE', ''),
                        help='Build a private APK for this 32-character device code')
    parser.add_argument('--enrollment', action='store_true',
                        help='Build an enrollment-only APK for private installation')
    options = parser.parse_args()
    device = options.allowed_device.strip().upper()
    repo = options.github_repo
    if repo and (not re.fullmatch(r'[A-Za-z0-9-]+/[A-Za-z0-9_.-]+', repo) or repo.endswith(('/.', '/..'))):
        parser.error('--github-repo must be owner/repo')
    if device and not re.fullmatch(r'[0-9A-F]{32}', device):
        parser.error('--allowed-device must be a 32-character hexadecimal code')
    if options.enrollment and (device or repo):
        parser.error('--enrollment cannot be combined with --allowed-device or --github-repo')
    version_code = ENROLLMENT_VERSION_CODE if options.enrollment else VERSION_CODE
    key = options.keystore.resolve() if options.keystore else None
    if key is not None and not key.is_file():
        raise SystemExit('Existing signing key was not found; refusing to generate a different update identity.')
    platform = options.platform.resolve()
    tools = options.tools.resolve()
    out = ROOT / 'build'
    out.mkdir(exist_ok=True)
    for child in ['classes', 'dex']:
        shutil.rmtree(out / child, ignore_errors=True)
        (out / child).mkdir()
    jar = platform / 'android.jar'
    main = ROOT / 'app/src/main'
    run('node', ROOT / 'tools/generate_player_icons.cjs')
    run(tools / 'aapt2', 'compile', '--dir', main / 'res', '-o', out / 'resources.zip')
    run(tools / 'aapt2', 'link', '-o', out / 'resources.apk', '-I', jar,
        '--manifest', main / 'AndroidManifest.xml', '--version-code', version_code,
        '--version-name', VERSION_NAME, '-A', main / 'assets', out / 'resources.zip')
    sources = sorted((main / 'java').rglob('*.java'))
    compiler = ['java', '-jar', options.ecj.resolve()] if options.ecj else ['javac']
    boot = os.pathsep.join([str(jar), str(tools / 'core-lambda-stubs.jar')])
    run(*compiler, '-encoding', 'UTF-8', '-source', '8', '-target', '8', '-bootclasspath', boot,
        '-cp', ROOT / 'libs/jsoup.jar', '-d', out / 'classes', *sources)
    run('python3', ROOT / 'tools/check_player_api.py', '--classes', out / 'classes',
        '--api-history', platform / 'data/api-versions.xml', '--min-sdk', '26', '--include-auth')
    with zipfile.ZipFile(out / 'classes.jar', 'w') as archive:
        for file in sorted((out / 'classes').rglob('*.class')):
            archive.write(file, file.relative_to(out / 'classes'))
    run('java', '-cp', tools / 'lib/d8.jar', 'com.android.tools.r8.D8', '--release',
        '--min-api', '26', '--lib', jar, '--output', out / 'dex', out / 'classes.jar', ROOT / 'libs/jsoup.jar')
    shutil.copyfile(out / 'resources.apk', out / 'unsigned.apk')
    with zipfile.ZipFile(out / 'unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as archive:
        if device:
            archive.writestr('assets/allowed-device.txt', device.encode('ascii'))
        elif not options.enrollment:
            archive.writestr('assets/public-install.txt', b'public')
        if repo:
            archive.writestr('assets/github-update-repository.txt', repo.encode('ascii'))
        for file in sorted((out / 'dex').glob('*.dex')):
            archive.write(file, file.name)
    run(tools / 'zipalign', '-f', '-p', '4', out / 'unsigned.apk', out / 'aligned.apk')
    suffix = '-enrollment' if options.enrollment else ''
    apk = out / f'Download-Rooz-{VERSION_NAME}{suffix}.apk'
    if options.unsigned:
        unsigned_apk = out / f'Download-Rooz-{VERSION_NAME}{suffix}-unsigned.apk'
        shutil.copyfile(out / 'aligned.apk', unsigned_apk)
        run(tools / 'zipalign', '-c', '-v', '4', unsigned_apk)
        print('Unsigned APK for offline signing:', unsigned_apk)
        return
    signing_env = os.environ.copy()
    if 'ROOZ_KEYSTORE_PASSWORD' not in signing_env:
        signing_env['ROOZ_KEYSTORE_PASSWORD'] = getpass.getpass('Keystore password: ')
    signing_env.setdefault('ROOZ_KEY_PASSWORD', signing_env['ROOZ_KEYSTORE_PASSWORD'])
    run('java', '-jar', tools / 'lib/apksigner.jar', 'sign', '--ks', key,
        '--ks-pass', 'env:ROOZ_KEYSTORE_PASSWORD', '--key-pass', 'env:ROOZ_KEY_PASSWORD',
        '--v1-signing-enabled', 'true', '--v2-signing-enabled', 'true', '--v3-signing-enabled', 'true',
        '--out', apk, out / 'aligned.apk', env=signing_env)
    run('java', '-jar', tools / 'lib/apksigner.jar', 'verify', '--verbose', apk)
    run(tools / 'zipalign', '-c', '-v', '4', apk)
    print('APK:', apk)

if __name__ == '__main__':
    main()
