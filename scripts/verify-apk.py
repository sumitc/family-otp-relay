#!/usr/bin/env python3
"""Structural smoke test for a freshly built Improm APK.

Checks the archive, manifest, version fields, the default-SMS components,
core DEX classes, and the no-network rule. Run by scripts/build-gradle.sh.
"""
import importlib.util
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
spec = importlib.util.spec_from_file_location('pm', ROOT / 'scripts' / 'patch-manifest.py')
pm = importlib.util.module_from_spec(spec)
spec.loader.exec_module(pm)


def main():
    apk, want_name, want_code = sys.argv[1], sys.argv[2], int(sys.argv[3])
    errors = []

    with zipfile.ZipFile(apk) as z:
        corrupt = z.testzip()
        if corrupt:
            errors.append(f'corrupt archive entry: {corrupt}')
        names = set(z.namelist())
        for required in ('AndroidManifest.xml', 'classes.dex', 'resources.arsc'):
            if required not in names:
                errors.append(f'missing {required}')
        manifest = z.read('AndroidManifest.xml')
        dex = b''.join(z.read(n) for n in sorted(names)
                       if n.startswith('classes') and n.endswith('.dex'))
        resources = z.read('resources.arsc')

    try:
        pool, _, attrs = pm.parse(manifest)
    except Exception as e:
        errors.append(f'manifest parse failed: {e}')
        pool, attrs = {}, []
    else:
        got_name = next((a[2] for a in attrs if a[0] == 'versionName'), None)
        got_code = next((a[2] for a in attrs if a[0] == 'versionCode'), None)
        if got_name is None or pool.get(got_name) != want_name:
            errors.append(f'versionName mismatch: {pool.get(got_name)} != {want_name}')
        if got_code != want_code:
            errors.append(f'versionCode mismatch: {got_code} != {want_code}')
        strings = set(pool.values())
        for required in (
            'com.familyrelay.local',
            'android.intent.action.MAIN',
            'android.intent.category.LAUNCHER',
            'InboxActivity',
            'ComposeActivity',
            'ForwardSetupActivity',
            'android.intent.action.SENDTO',
            'android.provider.Telephony.SMS_DELIVER',
            'android.provider.Telephony.WAP_PUSH_DELIVER',
            'application/vnd.wap.mms-message',
            'android.intent.action.RESPOND_VIA_MESSAGE',
            'android.permission.SEND_RESPOND_VIA_MESSAGE',
            'android.permission.BROADCAST_WAP_PUSH',
            'RespondViaMessageService',
            'MmsPushReceiver',
            'MmsDownloadReceiver',
            'android.permission.RECEIVE_MMS',
            'android.permission.READ_SMS',
            'android.permission.BROADCAST_SMS',
            'sms',
            'smsto',
        ):
            if not any(required in s for s in strings):
                errors.append(f'manifest missing {required}')
        if 'android.permission.INTERNET' in strings:
            errors.append('manifest must not request INTERNET')
        # Receiving picture messages is implemented; composing them lands in
        # M3, so the SMS app still must not advertise the MMS compose schemes.
        if 'mms' in strings or 'mmsto' in strings:
            errors.append('manifest must not declare MMS schemes')
        if 'LockedBootCompleted' in strings:
            errors.append('unexpected manifest entry')

    for cls in (
        'Lcom/familyrelay/local/sms/CodesActivity;',
        'Lcom/familyrelay/local/sms/OtpWorkspace;',
        'Lcom/familyrelay/local/SmsReceiver;',
        'Lcom/familyrelay/local/RelayStore;',
        'Lcom/familyrelay/local/PhoneProfile;',
        'Lcom/familyrelay/local/sms/InboxActivity;',
        'Lcom/familyrelay/local/sms/ThreadActivity;',
        'Lcom/familyrelay/local/sms/ComposeActivity;',
        'Lcom/familyrelay/local/sms/ForwardSetupActivity;',
        'Lcom/familyrelay/local/sms/SmsDeliverReceiver;',
        'Lcom/familyrelay/local/sms/MmsPushReceiver;',
        'Lcom/familyrelay/local/sms/MmsDownloadReceiver;',
        'Lcom/familyrelay/local/sms/MmsStore;',
        'Lcom/familyrelay/local/sms/MmsPdu;',
        'Lcom/familyrelay/local/sms/RespondViaMessageService;',
        'Lcom/familyrelay/local/sms/MessageClassifier;',
        'Lcom/familyrelay/local/sms/SmsSender;',
    ):
        if cls.encode() not in dex:
            errors.append(f'DEX missing {cls}')
    if len(dex) < 10000:
        errors.append(f'DEX suspiciously small: {len(dex)} bytes')

    # Shipped copy must match the current token set; retired UI must not return.
    # Localized labels live in resources.arsc, so search code and resources.
    shipped = dex + resources
    for token in (
        'Forwarding on', 'Forwarding paused', 'Make Improm your SMS app',
        'Messages', 'Verification code', 'Picture message',
        'Messages \u00b7 on device', 'Tap to download', 'Code copied',
        'Never deleted', 'No old promos',
    ):
        if token.encode('utf-8') not in shipped:
            errors.append(f'APK missing UI text: {token}')
    for hindi in ('संदेश', 'नया संदेश', 'कोड और फ़ॉरवर्डिंग', 'फ़ॉरवर्डिंग चालू'):
        if hindi.encode('utf-8') not in resources:
            errors.append(f'APK missing Hindi string: {hindi}')
    for stale in (
        b'FORWARDING ON', b'FORWARDING PAUSED', b'FORWARDING RULES',
        b'Forwarding settings', b'Choose allowed senders', b'Forward here',
    ):
        if stale in dex:
            errors.append(f'DEX contains removed UI text: {stale.decode()}')

    size = Path(apk).stat().st_size
    if size > 6 * 1024 * 1024:
        errors.append(f'APK exceeds the 6MB budget: {size} bytes')

    if errors:
        print('APK VERIFICATION FAILED:')
        for error in errors:
            print(f'  - {error}')
        sys.exit(1)
    print(f'APK verified: messenger components, launcher, no INTERNET, '
          f'{want_name}/{want_code}, {size} bytes')


if __name__ == '__main__':
    main()
