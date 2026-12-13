#!/usr/bin/env python3
"""Exercise real /act gestures against the test APK's redrawing WebView, without root or a model."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import re
import shlex
import subprocess
import time
import urllib.error
import urllib.request


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--device', required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    if not args.device.startswith('emulator-'):
        parser.error('this runner configures accessibility and is restricted to emulators')
    adb = ['adb', '-s', args.device]

    def shell(*command):
        return subprocess.check_output(adb + ['shell', shlex.join(command)], text=True, timeout=15).strip()

    assert shell('id', '-u') == '2000', 'ADB shell must not run as root'
    shell('am', 'force-stop', 'com.android.cli.interact.instrumentation')
    component = 'com.termux/app.dsh.mobile.DshAccessibilityService'
    original_services = shell('settings', 'get', 'secure', 'enabled_accessibility_services')
    original_enabled = shell('settings', 'get', 'secure', 'accessibility_enabled')
    ports = []
    evidence = {'device': args.device, 'shellUid': 2000, 'cases': []}

    def forward(remote):
        port = subprocess.check_output(adb + ['forward', 'tcp:0', f'tcp:{remote}'], text=True).strip()
        ports.append(port)
        return f'http://127.0.0.1:{port}'

    def request(base, method, path, body=None, token=None):
        headers = {'Content-Type': 'application/json'}
        if token:
            headers['X-DSH-Token'] = token
        req = urllib.request.Request(base + path, method=method, headers=headers,
            data=None if body is None else json.dumps(body).encode())
        try:
            with urllib.request.urlopen(req, timeout=30) as response:
                return response.status, json.load(response)
        except urllib.error.HTTPError as error:
            return error.code, json.load(error)

    def wait_for(function, predicate, timeout=10):
        deadline = time.monotonic() + timeout
        value = None
        while time.monotonic() < deadline:
            value = function()
            if predicate(value):
                return value
            time.sleep(.08)
        raise AssertionError(f'condition timed out: {value}')

    def set_accessibility(enabled):
        services = [s for s in original_services.split(':') if s not in ('', 'null', component)]
        if enabled:
            # Instrumentation/process restarts can leave the component in Android's crashed set.
            set_accessibility(False)
            services.append(component)
        shell('settings', 'put', 'secure', 'enabled_accessibility_services', ':'.join(services))
        shell('settings', 'put', 'secure', 'accessibility_enabled', '1' if services else '0')
        wait_for(lambda: shell('content', 'query', '--uri', 'content://com.termux.adb/state'),
                 lambda value: f'a11yConnected, value={str(enabled).lower()}' in value)

    def record(name, **details):
        evidence['cases'].append({'name': name, 'passed': True, **details})
        print('PASS:', name, flush=True)

    try:
        bridge = forward(3083)
        token_row = shell('content', 'query', '--uri', 'content://com.termux.adb/token')
        token = re.search(r'key=token, value=([^\r\n]+)', token_row)[1].strip()
        api = lambda method, path, body=None: request(bridge, method, path, body, token)
        status_code, status = api('GET', '/status')
        assert status_code == 200 and status['engine']['priv_mode'] == 'normal', status
        assert int(status['app']['uid']) > 10000, status['app']
        evidence.update(appUid=status['app']['uid'], privMode='normal',
            sdk=shell('getprop', 'ro.build.version.sdk'),
            fingerprint=shell('getprop', 'ro.build.fingerprint'))
        set_accessibility(True)
        shell('am', 'force-stop', 'com.termux.test')
        shell('am', 'start', '-n', 'com.termux.test/app.dsh.mobile.ActionFormTargetActivity')
        fixture = forward(19283)

        def state():
            try:
                return request(fixture, 'GET', '/state')[1]
            except (OSError, ValueError):
                return {}

        wait_for(state, lambda s: len(s.get('rects', [])) == 5)

        def reset():
            value = request(fixture, 'POST', '/reset', {})[1]
            assert value['mask'] == value['clicks'] == 0, value
            assert value['appUid'] > 10000
            return value

        def points(value):
            scale = value['viewWidth'] / value['width']
            return {r['id']: [round(value['originX'] + r['x'] * scale),
                              round(value['originY'] + r['y'] * scale)] for r in value['rects']}

        for iteration in range(5):
            positions = points(reset())
            code, result = api('POST', '/act', {'steps': [{'tapXY': positions[str(i)]} for i in range(4)]})
            assert code == 200 and result['ok'] and len(result['steps']) == 4, result
            for step in result['steps']:
                assert step['gestureCompletion'] == 'completed', step
                assert step['verified'] is False and step['verificationPerformed'] is False, step
                assert step['verifyHow'] == 'none', step
            final = wait_for(state, lambda s: s.get('mask') == 15 and s.get('clicks') == 4)
            assert final['redraws'] == 5, final
            assert final['checked'] == [True] * 4, final
            record(f'four sequential taps survive DOM replacement {iteration + 1}', receipt=result, dom=final)

        positions = points(reset())
        code, result = api('POST', '/act', {'steps': [{'tapXY': positions['0'],
            'expect': {'anyText': ['Selected 1'], 'timeoutMs': 2000}}]})
        assert code == 200 and result['ok'] and result['steps'][0]['verified'], result
        assert result['steps'][0]['verificationPerformed'], result
        record('explicit expectation succeeds after gesture completion', receipt=result, dom=state())

        for on_fail in ['stop', 'continue']:
            positions = points(reset())
            code, result = api('POST', '/act', {'onFail': on_fail, 'steps': [
                {'tapXY': positions['0'], 'expect': {'anyText': ['never-present-sentinel'], 'timeoutMs': 250}},
                {'tapXY': positions['1']}]})
            assert code == 200 and result['ok'] is False and result['failedAt'] == 0, result
            assert len(result['steps']) == (1 if on_fail == 'stop' else 2), result
            final = wait_for(state, lambda s: s.get('mask') == (1 if on_fail == 'stop' else 3))
            assert final['checked'] == ([True, False, False, False] if on_fail == 'stop'
                                        else [True, True, False, False]), final
            record(f'failed expectation with onFail:{on_fail}', receipt=result, dom=final)

        positions = points(reset())
        probe = positions['probe']
        # Wait until the page receives DOWN, then cancel through a separate real dispatch.
        with ThreadPoolExecutor(max_workers=1) as worker:
            future = worker.submit(api, 'POST', '/act', {'onFail': 'continue', 'steps': [
                {'swipe': {'x1': probe[0], 'y1': probe[1], 'x2': probe[0] + 30,
                           'y2': probe[1], 'durationMs': 4000, 'human': False}},
                {'tapXY': positions['0']}]})
            wait_for(state, lambda s: s.get('downs', 0) > 0, timeout=5)
            code, cancel = api('POST', '/gesture', {'type': 'tap', 'x': probe[0], 'y': probe[1]})
            assert code == 200 and cancel['ok'], cancel
            code, result = future.result(timeout=10)
        assert code == 200 and result['ok'] is False and result['failedAt'] == 0, result
        assert len(result['steps']) == 1 and result['steps'][0]['gestureCompletion'] == 'cancelled', result
        final = wait_for(state, lambda s: s.get('ups', 0) > 0)
        assert final['mask'] == final['clicks'] == 0, final
        assert final['checked'] == [False] * 4, final
        record('cancelled gesture stops batch even with onFail:continue', receipt=result, dom=final)

        initial = request(fixture, 'POST', '/scroll', {})[1]
        scale = initial['viewWidth'] / initial['width']
        x = round(initial['originX'] + initial['viewWidth'] * .75)
        y1 = round(initial['originY'] + initial['height'] * scale * .8)
        y2 = round(initial['originY'] + initial['height'] * scale * .4)
        code, result = api('POST', '/act', {'steps': [{'swipe': {
            'x1': x, 'y1': y1, 'x2': x, 'y2': y2, 'durationMs': 800, 'human': False}}]})
        assert code == 200 and result['ok'], result
        final = wait_for(state, lambda s: s.get('scrollY', 0) > 100)
        gesture = json.loads(result['steps'][0]['result'])['gesture']
        assert gesture['from'] == [x, y1] and gesture['to'] == [x, y2], gesture
        record('finger-up swipe moves page toward later content', receipt=result,
               beforeScrollY=initial['scrollY'], afterScrollY=final['scrollY'])

        request(fixture, 'POST', '/scroll', {})
        code, result = api('POST', '/act', {'steps': [{'op': 'scroll-node', 'direction': 'forward', 'count': 1}]})
        assert code == 200 and result['ok'], result
        final = wait_for(state, lambda s: s.get('scrollY', 0) > 100)
        record('node scroll reaches later content through /act primitive', receipt=result, afterScrollY=final['scrollY'])

        reset()
        set_accessibility(False)
        code, result = api('POST', '/act', {'steps': [{'tapXY': positions['0']}]})
        assert code == 503 and result['error'] == 'a11y_off' and not result['retryable'], result
        assert state()['mask'] == 0
        assert api('GET', '/status')[0] == 200
        record('disabled accessibility returns capability error; independent status remains available', receipt=result)
        evidence['passed'] = True
    finally:
        shell('settings', 'put', 'secure', 'enabled_accessibility_services',
              '' if original_services == 'null' else original_services)
        shell('settings', 'put', 'secure', 'accessibility_enabled',
              '0' if original_enabled == 'null' else original_enabled)
        for port in ports:
            subprocess.run(adb + ['forward', '--remove', 'tcp:' + port], check=False, capture_output=True)
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(evidence, ensure_ascii=False, indent=2) + '\n')


if __name__ == '__main__':
    main()
