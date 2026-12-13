#!/usr/bin/env python3
"""Check actual asset inputs (including gitignored files) against deployment code and retired tools."""
from pathlib import Path
import ast
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / 'app/src/main/assets'
JAVA = ROOT / 'app/src/main/java'
errors = []

# This must use the filesystem, not rg/git file lists: node_modules ignores once hid a shipped adapter.
for source in JAVA.rglob('*.kt'):
    for asset in re.findall(r'assets\.open\("([^"$]+)"\)', source.read_text()):
        if not (ASSETS / asset).is_file():
            errors.append(f'{source.relative_to(ROOT)}: missing asset {asset}')

overlay = (JAVA / 'app/dsh/mobile/engine/AndroidOverlay.kt').read_text()
gates = set()
for name in ['AGENT_GATES', 'AGENT_GATES_PRIV']:
    block = re.search(r'val ' + name + r' = listOf\((.*?)\)', overlay, re.S)
    if not block:
        errors.append(f'missing gate registry {name}')
        continue
    gates.update(re.findall(r'"([^"]+)"', block[1]))
actual_gates = {p.name for p in (ASSETS / 'gates').iterdir() if p.is_file()}
if actual_gates != gates:
    errors.append(f'gate/deployment mismatch: undeployed={sorted(actual_gates-gates)}, missing={sorted(gates-actual_gates)}')

for relative in re.findall(r'name: \./(android-plugins/[^\s]+)', overlay):
    if not (ASSETS / relative).is_file():
        errors.append(f'missing registered plugin asset: {relative}')
for name in ['package.json', 'index.js', 'client.js']:
    if not (ASSETS / 'android-plugins/mobile-progress' / name).is_file():
        errors.append(f'missing mobile-progress asset: {name}')

adapter = ASSETS / 'runtime-overlay/lib/node_modules/node-pty'
for relative in ['package.json', 'lib/index.js']:
    path = adapter / relative
    if not path.is_file():
        errors.append(f'missing node-pty adapter {relative}')
    elif subprocess.run(['git', 'check-ignore', '-q', str(path)], cwd=ROOT).returncode == 0:
        errors.append(f'node-pty source is hidden by gitignore: {path.relative_to(ROOT)}')

for directory in ['runtime', 'tools', 'extensions', 'android-stub']:
    stale = [str(p.relative_to(ASSETS)) for p in (ASSETS / directory).rglob('*') if p.is_file()]
    if stale:
        errors.append(f'retired asset directory: {stale}')
for path in ASSETS.rglob('*'):
    if path.is_file() and (path.suffix in ['.bak', '.tmp', '.pyc'] or '__pycache__' in path.parts):
        errors.append(f'build/cache artifact in assets: {path.relative_to(ASSETS)}')
if (ASSETS / 'runtime.zip').exists():
    errors.append('retired full-prefix runtime.zip would enter the APK')

router = (JAVA / 'app/dsh/mobile/bridge/Router.kt').read_text()
for route in re.findall(r'path == "([^"]+)"', router):
    if route == '/say' or route.startswith(('/runtime/', '/daemon/')):
        errors.append(f'retired route still registered: {route}')

# Parse shipped helpers and repository tools without executing their device actions.
counts = {'python': 0, 'shell': 0, 'javascript': 0}
for directory in [ROOT / 'scripts', ROOT / 'tools', ASSETS]:
    for path in directory.rglob('*'):
        if not path.is_file():
            continue
        command = None
        if path.suffix == '.py':
            counts['python'] += 1
            try:
                ast.parse(path.read_text(), filename=str(path.relative_to(ROOT)))
            except SyntaxError as error:
                errors.append(str(error))
        elif path.suffix == '.sh' or path.parent == ASSETS / 'gates':
            counts['shell'] += 1
            command = ['bash', '-n', str(path)]
        elif path.suffix in ['.js', '.mjs']:
            counts['javascript'] += 1
            command = ['node', '--check', str(path)]
        if command:
            result = subprocess.run(command, capture_output=True, text=True)
            if result.returncode:
                errors.append(f'{path.relative_to(ROOT)}: {result.stderr.strip()}')

if errors:
    sys.exit('\n'.join('FAIL: ' + error for error in errors))
print(f'PASS: {len(gates)} gate assets match deployment; literal assets exist; PTY source visible; retired inputs/routes absent')
print(f'PASS: syntax checked {counts}')
