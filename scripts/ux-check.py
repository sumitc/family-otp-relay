#!/usr/bin/env python3
"""UX regression suite for the single OTP workspace and messenger dialogs.

Source-level checks are deliberate: the APK has no instrumentation tests and
no emulator is available. Each case maps to a user-visible behaviour that has
broken before, so a future edit fails the build instead of shipping silently.
"""
import re
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
CODES = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/CodesActivity.java').read_text()
PANEL = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/CodesPanel.java').read_text()
FORWARD_SETUP = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/ForwardSetupActivity.java').read_text()
WORKSPACE = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/OtpWorkspace.java').read_text()
SETUP = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/RelaySetup.java').read_text()
RELAY_CONTACTS = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/RelayContacts.java').read_text()
RELAY_SETTINGS = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/RelaySettingsActivity.java').read_text()
INBOX = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/InboxActivity.java').read_text()
THREAD = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/ThreadActivity.java').read_text()
COMPOSE = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/ComposeActivity.java').read_text()
NOTIFY = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/MessageNotifications.java').read_text()
RELAY_NOTIFY = (ROOT / 'source/com/familyrelay/local/RelayNotifications.java').read_text()
STORE = (ROOT / 'source/com/familyrelay/local/RelayStore.java').read_text()
RECEIVER = (ROOT / 'source/com/familyrelay/local/SmsReceiver.java').read_text()
QUEUE = (ROOT / 'app/src/main/java/com/familyrelay/local/RelayQueue.java').read_text()
DELIVERY = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/DeliveryTicks.java').read_text()
SENT_RECEIVER = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/ComposeSentReceiver.java').read_text()
SEND_FAILURES = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/SendFailures.java').read_text()
CONTACT_NAMES = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/ContactNames.java').read_text()
SMS_REPO = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/SmsRepository.java').read_text()
TOKENS = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/Tokens.java').read_text()
MANIFEST = (ROOT / 'app/src/main/AndroidManifest.xml').read_text()
APPLOCALE = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/AppLocale.java').read_text()
STRINGS_EN = (ROOT / 'app/src/main/res/values/strings.xml').read_text()
STRINGS_HI = (ROOT / 'app/src/main/res/values-hi/strings.xml').read_text()
PROTECT = (ROOT / 'source/com/familyrelay/local/UiProtection.java').read_text()

CASES = []


def case(name):
    def register(fn):
        CASES.append((name, fn))
        return fn
    return register


def method(src, name, params=None):
    """Return the full body of `name(...)` (optionally matching params) with braces."""
    args = r'[^)]*' if params is None else re.escape(params)
    match = re.search(
        r'\b(?:(?:private|protected|public|static|final)\s+)*'
        r'(?:void|boolean|int|long|float|double|char|[A-Z]\w*(?:\.\w+)*)\s+' +
        re.escape(name) + r'\s*\(' + args + r'\)\s*\{', src)
    if not match:
        raise AssertionError(f'method {name}() not found')
    start = match.end() - 1
    depth = 0
    for i in range(start, len(src)):
        if src[i] == '{':
            depth += 1
        elif src[i] == '}':
            depth -= 1
            if depth == 0:
                return src[start:i + 1]
    raise AssertionError(f'method {name}() has no closing brace')


def parse_strings(text):
    root = ET.fromstring(text)
    out = {}
    for node in root.findall('string'):
        value = node.text or ''
        if len(value) >= 2 and value.startswith('"') and value.endswith('"'):
            value = value[1:-1]
        out[node.attrib['name']] = value
    return out


def builders(src):
    out = []
    for match in re.finditer(r'new AlertDialog\.Builder', src):
        end = src.find('.create()', match.start())
        if end >= 0:
            out.append(src[match.start():end + len('.create()')])
    return out


def input_dialogs():
    out = []
    qr = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/RelayQr.java').read_text()
    sources = [
        ('editProfile', qr, 'edit'),
        ('pasteQr', SETUP, 'pasteQr'),
    ]
    for label, src, name in sources:
        # pick the overload that actually contains the dialog
        bodies = []
        for match in re.finditer(
            r'\b(?:(?:private|protected|public|static)\s+)*(?:void|[A-Z]\w*)\s+' +
            re.escape(name) + r'\s*\([^)]*\)\s*\{', src):
            start = match.end() - 1
            depth = 0
            for i in range(start, len(src)):
                if src[i] == '{': depth += 1
                elif src[i] == '}':
                    depth -= 1
                    if depth == 0:
                        bodies.append(src[start:i + 1]); break
        body = next((b for b in bodies if 'new AlertDialog.Builder' in b), None)
        if body is None:
            raise AssertionError(f'{name}: no AlertDialog with a custom view')
        chains = [chain for chain in builders(body) if '.setView(' in chain]
        if not chains:
            raise AssertionError(f'{name}: no AlertDialog with a custom view')
        out.append((label, body, chains[0]))
    return out


# --- Single OTP workspace ---------------------------------------------------

@case('workspace.single_home')
def workspace_single_home():
    errors = []
    if 'MainActivity' in MANIFEST or Path(ROOT / 'source/com/familyrelay/local/MainActivity.java').exists():
        errors.append('the Live/People shell still exists')
    for src, name in ((INBOX, 'inbox'), (RELAY_NOTIFY, 'status notification')):
        if 'MainActivity' in src:
            errors.append(f'{name} still links to the retired shell')
    menu = method(INBOX, 'showMenu')
    for stale in ('R.string.improm_relay', 'R.string.show_my_qr',
                  'R.string.new_message', 'R.string.filter_codes',
                  'R.string.refresh'):
        if stale in menu:
            errors.append(f'inbox overflow still has a duplicate or noisy entry {stale}')
    if 'R.string.archived' not in menu and 'R.string.inbox' not in menu:
        errors.append('inbox overflow lost archive toggle')
    if 'showThemePicker()' not in menu:
        errors.append('inbox overflow lost theme setting')
    return errors


@case('workspace.setup_workflow')
def workspace_setup_workflow():
    errors = []
    body = method(PANEL, 'renderRelay')
    for key in ('set_up_auto_forwarding', 'auto_forwarding', 'show_my_qr_receive',
                'sending_to_recipient', 'more_settings', 'forwarding_on',
                'forwarding_paused'):
        if f'R.string.{key}' not in body:
            errors.append(f'setup workflow lost label/state {key}')
    for call in ('ForwardSetupActivity.intent(activity)', 'setup.showOrCreateQr()',
                 'setup.requestEnable()',
                 'startActivity(RelaySettingsActivity.intent(activity))'):
        if call not in body:
            errors.append(f'setup workflow lost action {call}')
    for inline_step in ('R.string.forward_direction_hint', 'R.string.step_scan_qr',
                        'R.string.step_turn_on', 'R.string.scan_their_qr'):
        if inline_step in body:
            errors.append(f'inbox still renders inline onboarding bullet: {inline_step}')
    if body.count('Tokens.primaryButton(') != 1:
        errors.append('inbox must have only the one Set up auto-forwarding primaryButton')
    if body.count('Tokens.textLink(') != 2:
        errors.append('setup workflow must use textLink for Show my QR and More settings')

    # Guided full-screen wizard: one step at a time, one primary action per step.
    step1 = method(FORWARD_SETUP, 'renderScanStep')
    step2 = method(FORWARD_SETUP, 'renderEnableStep')
    for token in ('R.string.setup_step_1_of_2', 'R.string.scan_their_qr',
                  'setup.scanQr()', 'R.string.show_my_qr_receive',
                  'setup.showOrCreateQr()'):
        if token not in step1:
            errors.append(f'wizard step 1 lost {token}')
    if step1.count('Tokens.primaryButton(') != 1 or step1.count('Tokens.textLink(') != 1:
        errors.append('wizard step 1 must have 1 primary button and 1 text link')
    for forbidden in ('Switch', 'requestEnable', 'step_turn_on'):
        if forbidden in step1:
            errors.append(f'wizard step 1 leaks later-step UI: {forbidden}')
    for token in ('R.string.setup_step_2_of_2', 'R.string.sending_to_recipient',
                  'R.string.forwarding_on', 'R.string.forwarding_off',
                  'new Switch(this)', 'setup.requestEnable()',
                  'R.string.turn_on_forwarding', 'R.string.done',
                  'setContentDescription('):
        if token not in step2:
            errors.append(f'wizard step 2 lost {token}')
    if step2.count('Tokens.primaryButton(') != 1:
        errors.append('wizard step 2 must have exactly one primaryButton call site')
    for src, label in ((step1, 'step 1'), (step2, 'step 2')):
        for stale in ('setEllipsize', 'setSingleLine', 'setBackground(',
                      'Tokens.rounded(', 'more_add_options', 'OtpWorkspace.status('):
            if stale in src:
                errors.append(f'wizard {label} uses irregular component: {stale}')
    if 'setAutoEnableOnAuthorize(false)' not in FORWARD_SETUP:
        errors.append('wizard must pair in step 1 without auto-enabling before step 2')
    if 'setup.onActivityResult(requestCode, resultCode, data)' not in method(FORWARD_SETUP, 'onActivityResult'):
        errors.append('wizard does not forward scan results to RelaySetup')
    if 'setup.onRequestPermissionsResult(' not in method(FORWARD_SETUP, 'onRequestPermissionsResult'):
        errors.append('wizard does not forward permission results to RelaySetup')
    m = re.search(
        r'<activity\s+android:name="com\.familyrelay\.local\.sms\.'
        r'ForwardSetupActivity"[^>]*>', MANIFEST)
    if not m or 'android:exported="false"' not in m.group(0):
        errors.append('ForwardSetupActivity missing or exported in manifest')
    return errors


@case('workspace.received_from_and_toggle')
def workspace_received_from_and_toggle():
    errors = []
    state = method(WORKSPACE, 'state')
    if 'R.string.received_from' not in state:
        errors.append('received forwarded OTP does not name the paired sender')
    if 'ContactCard.samePhone' not in WORKSPACE:
        errors.append('received-from name lookup does not normalize phone numbers')
    if 'name="received_from"' not in STRINGS_EN or 'name="received_from"' not in STRINGS_HI:
        errors.append('missing received_from translation')
    body = method(PANEL, 'renderRelay')
    if 'new android.widget.Switch(activity)' not in body:
        errors.append('forwarding header lost the regular on/off switch')
    if ('setMinHeight(Tokens.dp(activity, 48))' not in body
            or 'setMinWidth(Tokens.dp(activity, 48))' not in body):
        errors.append('forwarding switch lost its 48dp row/touch target')
    if 'Tokens.rounded' in body:
        errors.append('oversized On/Off pill survived in the forwarding header')
    return errors


@case('workspace.component_guardrails')
def workspace_component_guardrails():
    errors = []
    body = method(PANEL, 'renderRelay')
    for stale in ('OtpWorkspace.status(', 'more_add_options', 'R.string.add_a_contact',
                  'secondaryRow', 'setEllipsize', 'setSingleLine', 'setBackground(',
                  'Tokens.rounded(', 'new Button(', 'new android.widget.Button('):
        if stale in body:
            errors.append(f'irregular/cutoff component returned to Codes header: {stale}')
    if 'TextView status(' in WORKSPACE or 'OtpWorkspace.status' in PANEL:
        errors.append('retired OtpWorkspace.status button-box strip survived')
    primary = method(TOKENS, 'primaryButton')
    for token in ('button.setTextColor(ON_PRIMARY)',
                  'button.setBackground(rounded(context, PRIMARY, 24))',
                  'button.setMinimumHeight(dp(context, 48))',
                  'button.setMaxLines(2)'):
        if token not in primary:
            errors.append(f'primaryButton token contract lost {token}')
    link = method(TOKENS, 'textLink')
    if 'setBackground' in link:
        errors.append('textLink secondary must not draw a background box')
    for token in ('link.setTextColor(PRIMARY)',
                  'link.setMinimumHeight(dp(context, 48))',
                  'link.setMaxLines(2)'):
        if token not in link:
            errors.append(f'textLink token contract lost {token}')
    for name, helper in (('primaryButton', primary), ('textLink', link)):
        if 'setEllipsize' in helper or 'setSingleLine' in helper:
            errors.append(f'{name} may ellipsize/cut off its label')
    return errors


@case('codes.home_filter_bubble')
def codes_home_filter_bubble():
    errors = []
    build_chips = method(INBOX, 'buildChips')
    if 'R.string.filter_codes' not in build_chips or 'Filter.CODES' not in build_chips:
        errors.append('home bubbles lost the Codes chip')
    add_chip = method(INBOX, 'addChip')
    if 'CodesActivity' in add_chip or 'startActivity' in add_chip:
        errors.append('Codes chip opens a separate Activity instead of filtering in place')
    if 'filter = value' not in add_chip:
        errors.append('chip click no longer updates the selected filter')
    if 'new CodesPanel(this)' not in INBOX or 'body.addView(codesView' not in INBOX:
        errors.append('CodesPanel is not hosted in the inbox body under the bubbles')
    handle = method(INBOX, 'handleIntent')
    if 'EXTRA_OPEN_CODES' not in handle or 'Filter.CODES' not in handle:
        errors.append('InboxActivity does not handle open_codes intent extra in place')
    for stale in ('setContentView', 'RecyclerView', 'SmsRepository.codes'):
        if stale in CODES:
            errors.append(f'CodesActivity shim still renders standalone UI: {stale}')
    intent = method(CODES, 'intent', 'Context context, boolean newest')
    if 'InboxActivity.class' not in intent or 'EXTRA_OPEN_CODES' not in intent:
        errors.append('CodesActivity.intent does not target Inbox Codes filter directly')
    if 'R.string.search_codes' not in INBOX:
        errors.append('inbox search hint does not switch for the Codes filter')
    return errors


@case('inbox.unread_time_column')
def inbox_unread_time_column():
    errors = []
    for token in ('time.setSingleLine(true)', 'time.setMaxLines(1)',
                  'Tokens.dp(InboxActivity.this, 72)'):
        if token not in INBOX:
            errors.append('unread badge can clip HH:mm to just the hour: '
                          'missing ' + token)
    bind = method(INBOX, 'bind')
    if 'time.setText(SmsRepository.time(conversation.date))' not in bind:
        errors.append('inbox rows lost the HH:mm time source')
    if '"HH:mm"' not in SMS_REPO:
        errors.append('same-day inbox rows lost the minute field')
    return errors


@case('workspace.qr_only_registration')
def workspace_qr_only_registration():
    errors = []
    add = method(RELAY_CONTACTS, 'add')
    for key in ('scan_contact_qr', 'paste_qr_text'):
        if f'R.string.{key}' not in add:
            errors.append('QR-only add menu lost ' + key)
    for stale in ('pick_from_contacts', 'ContactsContract', 'ACTION_PICK',
                  'pickContact', 'requestCode == 60'):
        if stale in SETUP or stale in RELAY_CONTACTS:
            errors.append('phonebook registration path survived: ' + stale)
    return errors


@case('workspace.settings_people_list')
def workspace_settings_people_list():
    errors = []
    render = method(RELAY_SETTINGS, 'render')
    for token in ('contact.name', 'contact.phone',
                  'setOnLongClickListener', 'confirmRemove(contact, isSelected)',
                  'remove_contact_hint', 'setup.selectContact(contact)',
                  'settings_switch_hint'):
        if token not in render:
            errors.append('settings people list lost ' + token)
    for stale in ('action(getString(R.string.forward_to_person)',
                  'R.string.forwarding_to_short), 12',
                  'action(getString(R.string.remove)'):
        if stale in render:
            errors.append('settings row still has a dead/right-side text action: '
                          + stale)
    return errors


@case('thread.message_links')
def thread_message_links():
    errors = []
    if 'MessageLinks.apply(body, message.body)' not in THREAD:
        errors.append('thread message body is not linkified/clickable')
    if 'Linkify.WEB_URLS' not in (ROOT / 'app/src/main/java/com/familyrelay/local/sms/MessageLinks.java').read_text():
        errors.append('MessageLinks missing web/email/phone linkify')
    if 'PLAIN_NUMBER' not in (ROOT / 'app/src/main/java/com/familyrelay/local/sms/MessageLinks.java').read_text():
        errors.append('MessageLinks missing plain-number copy handling')
    if 'MessageLinks.apply(body, message)' not in WORKSPACE:
        errors.append('relay message dialog does not make links/numbers actionable')
    return errors


@case('thread.delivery_ticks')
def thread_delivery_ticks():
    errors = []
    if 'DeliveryTicks.stamp(ThreadActivity.this, message)' not in THREAD:
        errors.append('thread no longer renders sent/delivered ticks')
    if '\\u2713\\u2713' not in DELIVERY:
        errors.append('delivered state lost its second tick')
    if 'Tokens.SUCCESS' not in DELIVERY:
        errors.append('delivered tick is not green')
    if 'SendFailures.load' not in DELIVERY:
        errors.append('failed send no longer shows the stored reason')
    return errors


@case('thread.live_delivery_refresh')
def thread_live_delivery_refresh():
    errors = []
    if 'new ContentObserver(main)' not in THREAD:
        errors.append('thread has no provider observer for delivery reports')
    if 'registerContentObserver(Telephony.Sms.CONTENT_URI' not in THREAD:
        errors.append('thread does not watch SMS status changes')
    if 'registerContentObserver(Telephony.Mms.CONTENT_URI' not in THREAD:
        errors.append('thread does not watch MMS changes')
    if 'unregisterContentObserver(observer)' not in THREAD:
        errors.append('thread observer is never unregistered')
    if 'main.postDelayed(refresh, 250L)' not in THREAD:
        errors.append('provider changes are not debounced before reload')
    return errors


@case('ui.keyboard_resize')
def ui_keyboard_resize():
    errors = []
    for activity in ('InboxActivity', 'ThreadActivity', 'ComposeActivity'):
        block = re.search(
            r'<activity\s+android:name="com\.familyrelay\.local\.sms\.'
            + activity + r'"[^>]*>', MANIFEST)
        if not block or 'android:windowSoftInputMode="adjustResize"' not in block.group(0):
            errors.append(activity + ' does not resize for the keyboard')
    if 'WindowInsets.Type.ime()' not in TOKENS:
        errors.append('root padding ignores the IME inset')
    for src, name in ((INBOX, 'inbox/codes'), (THREAD, 'thread'),
                      (COMPOSE, 'compose')):
        if 'Tokens.applyInsets(view, insets)' not in src:
            errors.append(name + ' does not use the shared inset handler')
    if 'body.addView(codesView' not in INBOX:
        errors.append('Codes view escaped the inbox inset container')
    return errors


@case('inbox.contact_names')
def inbox_contact_names():
    errors = []
    if 'android.permission.READ_CONTACTS' not in MANIFEST:
        errors.append('contacts permission is missing from the manifest')
    menu = method(INBOX, 'showMenu')
    if 'contactNamesLabel()' not in menu:
        errors.append('inbox overflow has no contact-name affordance')
    toggle = method(INBOX, 'toggleContactNames')
    for token in ('R.string.contact_names_prompt', 'CONTACTS_REQUEST',
                  'ContactNames.setEnabled'):
        if token not in toggle:
            errors.append('contact-name opt-in lost ' + token)
    if 'if (requestCode == CONTACTS_REQUEST)' not in INBOX:
        errors.append('contact permission result is not handled')
    if 'ContactNames.name(context, address)' not in SMS_REPO:
        errors.append('inbox titles do not resolve saved contacts')
    if 'getBoolean(KEY, true)' not in CONTACT_NAMES:
        errors.append('granted contacts permission should show names by default')
    return errors


@case('send.failure_reason')
def send_failure_reason():
    errors = []
    if 'SendFailures.record(context, rowId, getResultCode())' not in SENT_RECEIVER:
        errors.append('sent callback does not persist the carrier reason')
    if 'RESULT_NO_DEFAULT_SMS_APP' not in SEND_FAILURES:
        errors.append('missing-SIM send failure is not explained')
    return errors


@case('workspace.qr_and_scan')
def workspace_qr_and_scan():
    errors = []
    body = method(PANEL, 'renderRelay') + FORWARD_SETUP
    for token in ('setup.scanQr()', 'setup.showOrCreateQr()',
                  'R.string.scan_their_qr', 'R.string.show_my_qr_receive'):
        if token not in body:
            errors.append(f'Codes lost QR/scan path: {token}')
    if 'more_add_options' in body or 'R.string.scan_contact_qr' in body:
        errors.append('Codes top regressed to a contact-manager action label')
    scan = method(SETUP, 'scanQr')
    if 'openScanner()' not in scan or 'continuePendingScan()' not in scan:
        errors.append('step-1 scan can stop short of the scanner when profile is missing')
    if 'ScanActivity.class' not in SETUP:
        errors.append('scanQr no longer opens the scanner')
    qr = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/RelayQr.java').read_text()
    if 'image(activity, me)' not in qr:
        errors.append('QR dialog no longer renders the QR image')
    if 'R.string.qr_content_description' not in qr:
        errors.append('QR image lost its content description')
    if 'requestPermissions' not in SETUP:
        errors.append('profile creation lost phone-number permission request')
    return errors


@case('codes.first_time_scan_and_enable_flow')
def codes_first_time_scan_and_enable_flow():
    errors = []
    setup_src = SETUP
    for token in ('pendingScan = false', 'pendingShowQr = false'):
        if token not in method(SETUP, 'editProfile'):
            errors.append('cancelling QR details leaves stale pending flow flags')
    perm_result = method(SETUP, 'onRequestPermissionsResult')
    if 'pendingScan' not in perm_result:
        errors.append('number permission result does not resume pending scan')
    enable = method(SETUP, 'requestEnable')
    if 'turn_on_forwarding_question' not in enable or 'pendingAutoEnable = true' not in enable:
        errors.append('turn-on switch lost explicit consent before enabling')
    auto = method(SETUP, 'autoEnable')
    if 'requestPermissions(' not in auto or 'finishAutoEnable()' not in auto:
        errors.append('autoEnable lost permission request / finish chain')
    finish = method(SETUP, 'finishAutoEnable')
    if 'pendingAutoEnable = false' not in finish or 'store.setEnabled(true)' not in finish:
        errors.append('finishAutoEnable must clear pending flag and enable forwarding')
    return errors


@case('workspace.setup_and_contacts')
def workspace_setup_and_contacts():
    errors = []
    for name in ('addContact', 'manageContacts', 'selectContact',
                 'removeContact'):
        method(SETUP, name)
    body = method(PANEL, 'renderRelay')
    if 'setup.scanQr()' not in method(FORWARD_SETUP, 'renderScanStep'):
        errors.append('Codes setup has no direct scan-QR path')
    if 'setup.showOrCreateQr()' not in body and 'setup.showOrCreateQr()' not in FORWARD_SETUP:
        errors.append('Codes has no direct show-my-QR path')
    if 'setup.editProfile()' not in SETUP and 'RelayQr.edit(' not in SETUP:
        errors.append('QR setup lost edit-profile path')
    if 'setup.manageContacts()' not in body and 'RelaySettingsActivity.intent(' not in body:
        errors.append('Codes has no path to registered contacts/settings')
    if 'setup.requestEnable()' not in body:
        errors.append('Codes has no path to the existing consent flow')
    contacts = method(RELAY_CONTACTS, 'manage')
    if 'R.string.add_a_contact' not in contacts:
        errors.append('settings sheet cannot add another contact')
    if 'R.string.show_contact_names' not in contacts:
        errors.append('contact-name toggle did not move into the settings sheet')
    if 'setChecked(store.showNames())' not in contacts:
        errors.append('name toggle does not reflect the saved setting')
    for name in ('createProfile', 'editProfile', 'scanQr',
                 'pasteQr', 'requestEnable', 'showQr', 'showOrCreateQr'):
        method(SETUP, name)
    consent = method(SETUP, 'confirmContact')
    for token in ('authorize_and_forward', 'addContact(contact)',
                  'select(contact.phone)', 'autoEnable()'):
        if token not in consent:
            errors.append(f'authorize flow lost {token}')
    return errors


@case('workspace.single_code_list')
def workspace_single_code_list():
    errors = []
    for stale in ('renderActivity', 'activityLog', 'otp_activity',
                  'JSONArray events = store.otpEvents()'):
        if stale in PANEL or stale in CODES:
            errors.append('Codes still has a separate activity block: ' + stale)
    row = method(PANEL, 'row')
    if 'OtpWorkspace.state(' not in row:
        errors.append('relay state must stay merged into each code row')
    if 'otp_activity' in STRINGS_EN or 'otp_activity' in STRINGS_HI:
        errors.append('stale OTP activity heading string remains')
    return errors


@case('codes.live_sync')
def codes_live_sync():
    errors = []
    for token in ('registerContentObserver', 'Telephony.Sms.CONTENT_URI',
                  'unregisterContentObserver', 'store.registerListener',
                  'store.unregisterListener', 'load(true)'):
        if token not in PANEL:
            errors.append('Codes may show stale OTPs: missing ' + token)
    if 'CACHE_TTL_MS' in PANEL and 'load(boolean force)' not in PANEL:
        errors.append('cache TTL can block forced refresh')
    if 'codesPanel.start()' not in method(INBOX, 'onStart'):
        errors.append('InboxActivity does not start Codes observers on start')
    if 'codesPanel.stop()' not in method(INBOX, 'onStop'):
        errors.append('InboxActivity does not stop Codes observers on stop')
    if 'codesPanel.loadFresh()' not in method(INBOX, 'onResume'):
        errors.append('Codes does not refresh when inbox resumes')
    return errors


@case('workspace.per_code_status')
def workspace_per_code_status():
    errors = []
    body = method(PANEL, 'row')
    if 'OtpWorkspace.state(' not in body:
        errors.append('code rows do not show forwarding state')
    for token in ('R.string.stayed_on_phone', 'R.string.forwarded_state',
                  'R.string.forward_not_sent'):
        if token not in WORKSPACE:
            errors.append(f'workspace is missing {token}')
    if 'put("code", code.trim())' not in STORE:
        errors.append('relay events do not store the detected code')
    if 'OtpDetector.findCode(body)' not in RECEIVER:
        errors.append('receive path does not detect the code for the event')
    if '.put("code", code == null' not in QUEUE:
        errors.append('queued jobs do not carry the code through retries')
    return errors


@case('workspace.status_lookup')
def workspace_status_lookup():
    errors = []
    body = method(WORKSPACE, 'state')
    for token in ('code.equals(eventCode)', 'sameSender(',
                  '60 * 60 * 1000L', 'exact != null ? exact : recent',
                  'optBoolean("failed"', 'startsWith("Skipped")',
                  'startsWith("Received forwarded OTP")',
                  'startsWith("Skipped: forward from an unregistered sender")'):
        if token not in body:
            errors.append(f'status lookup lost {token}')
    if 'recipientName(store, recipient)' not in body:
        errors.append('forwarded label ignores the chosen contact name')
    return errors


@case('codes.forwarded_relay_otp')
def codes_forwarded_relay_otp():
    """Forwarded [Family Relay] OTPs must appear in Codes with the real code."""
    errors = []
    detector = (ROOT / 'source/com/familyrelay/local/OtpDetector.java').read_text()
    find_code = method(detector, 'findCode')
    for token in ('startsWith(RELAY_PREFIX)', 'regionMatches(true, 0, "From:", 0, 5)',
                  'text.substring(line + 1)', 'CONTEXT.matcher(text)'):
        if token not in find_code:
            errors.append('detector lost forwarded relay handling: ' + token)
    if 'OtpDetector.findCode(body)' not in SMS_REPO:
        errors.append('Codes query stopped using the forwarded-aware detector')
    if 'OtpDetector.isOtp(text)' not in (ROOT / 'app/src/main/java/com/familyrelay/local/sms/MessageClassifier.java').read_text():
        errors.append('classifier stopped using the forwarded-aware detector')
    receive = method(RECEIVER, 'process')
    if 'startsWith(OtpDetector.RELAY_PREFIX)' not in receive:
        errors.append('receive path lost the relay-loop guard')
    if 'OtpDetector.findCode(body)' not in receive:
        errors.append('receive path and Codes disagree on the detected code')
    return errors


@case('codes.relay_message_confirmation')
def codes_relay_message_confirmation():
    """Tapping a forwarded code shows the exact relay SMS and its conversation."""
    errors = []
    open_message = method(PANEL, 'openMessage')
    for token in ('OtpWorkspace.state(', 'OtpWorkspace.showRelayMessage(',
                  'OtpDetector.RELAY_PREFIX', 'openConversation(relay.recipient)',
                  'ThreadActivity.intent(activity, code.threadId, code.address)'):
        if token not in open_message:
            errors.append('code tap lost forwarded confirmation: ' + token)
    dialog = method(WORKSPACE, 'showRelayMessage')
    for token in ('R.string.relay_message_title', 'R.string.open_conversation',
                  'setTextIsSelectable(true)', 'UiProtection.show(dialog)'):
        if token not in dialog:
            errors.append('relay confirmation dialog lost: ' + token)
    dispatch = method(QUEUE, 'dispatch')
    for token in ('SmsSender.writeRelay(', 'SmsSender.EXTRA_ROW',
                  'markSubmitted(context, job.id, eventId, parts.size(), rowId)'):
        if token not in dispatch:
            errors.append('relay forward does not persist the sent SMS: ' + token)
    if 'SmsSender.markStatus(context, rowId' not in (ROOT / 'source/com/familyrelay/local/SendResultReceiver.java').read_text():
        errors.append('carrier result does not update the relay sent row')
    return errors


@case('workspace.notification_deep_link')
def workspace_notification_deep_link():
    errors = []
    if 'CodesActivity.intent(context, true)' not in NOTIFY:
        errors.append('OTP notifications do not focus the newest code in Codes')
    if 'classification.otp' not in NOTIFY:
        errors.append('deep link is not scoped to OTP messages')
    if 'CodesActivity.intent(context, true)' not in RELAY_NOTIFY:
        errors.append('relay status notification still opens the old shell')
    if 'open.putExtra("focus_newest", true)' not in CODES:
        errors.append('Codes intent has no newest-code focus extra')
    handle = method(INBOX, 'handleIntent')
    if 'getBooleanExtra("focus_newest", false)' not in handle:
        errors.append('InboxActivity does not read the focus extra')
    if 'codesPanel.setFocusNewest(' not in handle:
        errors.append('Codes filter is not told to focus the newest code')
    if 'OtpWorkspace.copyButton(activity, code.code, primaryCopy' not in method(PANEL, 'row'):
        errors.append('focused code does not make Copy the primary action')
    return errors


# --- Codes OTP hub --------------------------------------------------------

@case('codes.otp_hub')
def codes_otp_hub():
    errors = []
    if 'OtpWorkspace.state(' not in PANEL:
        errors.append('code rows do not carry their own relay state')
    if 'ScanActivity.class' not in PANEL + SETUP:
        errors.append('QR scan does not open the scanner')
    if 'R.string.filter_codes' not in method(INBOX, 'buildChips'):
        errors.append('Codes bubble lost its home filter slot')
    if 'Filter.CODES' not in method(INBOX, 'showGate'):
        errors.append('non-default-SMS gate lost its Codes and forwarding path')
    return errors


@case('codes.read_only')
def codes_read_only():
    errors = []
    body = method(PANEL, 'row')
    if 'copy(code.code)' not in body:
        errors.append('copy chip must still copy the code')
    if 'openMessage(code)' not in body:
        errors.append('tapping a code row must open the real SMS conversation')
    if 'ThreadActivity.intent' not in PANEL:
        errors.append('code rows do not navigate to the thread')
    if 'delete' in body.lower():
        errors.append('Codes rows must not delete provider messages')
    if 'SmsRepository.codes' not in PANEL:
        errors.append('Codes must read from the system provider')
    return errors


# --- Dialogs: "action button vanishes after typing" class ------------------

@case('dialog.input_has_actions')
def dialog_input_has_actions():
    errors = []
    dialogs = input_dialogs()
    if len(dialogs) != 2:
        errors.append(f'expected 2 input dialogs, found {len(dialogs)}')
    for name, _, chain in dialogs:
        if '.setPositiveButton(' not in chain:
            errors.append(f'{name}: input dialog has no action button')
        if '.setNegativeButton(' not in chain and '"Done"' not in chain:
            errors.append(f'{name}: input dialog has no dismiss button')
        if ', null)' not in chain:
            errors.append(f'{name}: action must not auto-dismiss on bad input')
    return errors


@case('dialog.keyboard_resize')
def dialog_keyboard_resize():
    errors = []
    if 'SOFT_INPUT_ADJUST_RESIZE' not in PROTECT:
        errors.append('dialogs do not resize for the keyboard')
    if 'window.setSoftInputMode(' not in PROTECT:
        errors.append('UiProtection.show does not apply the soft-input mode')
    if 'dialog.show()' not in PROTECT:
        errors.append('UiProtection.show no longer shows the dialog')
    if 'new AlertDialog.Builder' in CODES + PANEL:
        errors.append('a Codes dialog bypasses RelaySetup/UiProtection')
    return errors


@case('dialog.validation_keeps_button')
def dialog_validation_keeps_button():
    errors = []
    for name, body, _ in input_dialogs():
        if 'getButton(-1).setOnClickListener' not in body:
            errors.append(f'{name}: validation must use a custom action listener')
        catches = [m.group(1) for m in re.finditer(
            r'catch\s*\([^)]*\)\s*\{([^{}]*)\}', body)]
        if not catches:
            errors.append(f'{name}: no input validation branch')
        for catch in catches:
            if 'dismiss(' in catch or 'render()' in catch:
                errors.append(f'{name}: a validation error hides the dialog')
            if 'setError(' not in catch:
                errors.append(f'{name}: a validation error gives no inline hint')
    return errors


@case('dialog.no_hiding_or_watcher')
def dialog_no_hiding_or_watcher():
    errors = []
    if ('addTextChangedListener' in CODES + PANEL
            or 'TextWatcher' in CODES + PANEL):
        errors.append('a text watcher can mutate the form while typing')
    return errors


# --- Accessibility and font scaling ----------------------------------------

@case('a11y.touch_targets')
def a11y_touch_targets():
    errors = []
    if 'setMinimumHeight(Tokens.dp(context, 48))' not in method(WORKSPACE, 'copyButton'):
        errors.append('Copy button lost its 48dp minimum height')
    for name in ('primaryButton', 'textLink'):
        if 'setMinimumHeight(dp(context, 48))' not in method(TOKENS, name):
            errors.append(f'{name} lost its 48dp minimum height')
    small_target = re.compile(
        r'(?:setMinimumHeight|setMinHeight|setMinWidth|setMinimumWidth)'
        r'\([^;\n]*Tokens\.dp\((?:this|activity), (?:[1-3]\d|4[0-7])\)\)')
    if small_target.search(PANEL) or 'Tokens.dp(this, 38)' in CODES or 'Tokens.dp(this, 40)' in CODES:
        errors.append('Codes still has a sub-48dp interactive target')
    for src, name in ((COMPOSE, 'compose'), (THREAD, 'thread')):
        if re.search(r'LayoutParams\([^)]*Tokens\.dp\(this, 40\)', src):
            errors.append(f'{name} still fixes a control at 40dp')
    return errors


@case('a11y.descriptions')
def a11y_descriptions():
    errors = []
    for token in ('R.string.turn_on_notifications',
                  'R.string.qr_content_description'):
        if token not in INBOX + SETUP + (ROOT / 'app/src/main/java/com/familyrelay/local/sms/RelayQr.java').read_text():
            errors.append(f'missing accessible label {token}')
    if 'setContentDescription(label)' not in method(TOKENS, 'primaryButton'):
        errors.append('primaryButton has no accessible label')
    if 'setContentDescription(label)' not in method(TOKENS, 'textLink'):
        errors.append('textLink has no accessible label')
    if 'copy_code_action' not in method(WORKSPACE, 'copyButton'):
        errors.append('Copy button lost its code-specific label')
    if 'toggle.setContentDescription(' not in method(PANEL, 'renderRelay'):
        errors.append('forwarding switch has no accessible label')
    if 'toggle.setContentDescription(' not in method(FORWARD_SETUP, 'renderEnableStep'):
        errors.append('wizard switch has no accessible label')
    if 'R.string.download_picture_message' not in THREAD:
        errors.append('pending picture has no download label')
    return errors


@case('a11y.talkback_rows')
def a11y_talkback_rows():
    errors = []
    for src, name in ((INBOX, 'inbox row'), (THREAD, 'message row')):
        if 'Accessibility.hideChildren(' not in src:
            errors.append(f'{name} does not collapse child labels')
    row = method(PANEL, 'row')
    if 'row.setContentDescription(' not in row or 'R.string.copy_row_description' not in row:
        errors.append('code row lost its content description')
    if 'IMPORTANT_FOR_ACCESSIBILITY_NO' not in THREAD:
        errors.append('picture view is still announced when hidden')
    return errors


@case('a11y.font_scale')
def a11y_font_scale():
    errors = []
    for src, name in ((INBOX, 'inbox'), (THREAD, 'thread'),
                      (COMPOSE, 'compose'), (PANEL, 'codes'),
                      (FORWARD_SETUP, 'forward-setup')):
        if not re.search(r'setMin(?:imum)?Height\(Tokens\.dp\((?:this|activity), 48\)\)', src):
            errors.append(f'{name} has no 48dp minimum on a text control')
        if 'COMPLEX_UNIT_PX' in src:
            errors.append(f'{name} sets text in px, breaking font scale')
    return errors


# --- Indic strings ---------------------------------------------------------

@case('i18n.resource_parity')
def i18n_resource_parity():
    errors = []
    en = parse_strings(STRINGS_EN)
    hi = parse_strings(STRINGS_HI)
    if len(en) < 100:
        errors.append('default string resource set is too small')
    if set(en) != set(hi):
        errors.append('English and Hindi resource keys differ')
    for key, value in hi.items():
        if not value.strip():
            errors.append(f'Hindi string {key} is empty')
    return errors


@case('i18n.format_parity')
def i18n_format_parity():
    errors = []
    en = parse_strings(STRINGS_EN)
    hi = parse_strings(STRINGS_HI)
    fmt = re.compile(r'%[0-9]+\$[sd]')
    for key, value in en.items():
        if sorted(fmt.findall(value)) != sorted(fmt.findall(hi.get(key, ''))):
            errors.append(f'{key} format arguments differ across locales')
    return errors


@case('i18n.hindi_strings')
def i18n_hindi_strings():
    errors = []
    hi = parse_strings(STRINGS_HI)
    devanagari = re.compile(r'[\u0900-\u097f]')
    for key in ('messages', 'new_message', 'codes_and_forwarding',
                'forwarding_on', 'copy', 'send', 'language',
                'forwarded_state', 'set_up_forwarding',
                'set_up_auto_forwarding', 'forward_direction_hint',
                'step_scan_qr', 'step_turn_on', 'scan_their_qr',
                'show_my_qr_receive', 'scan_needs_number_hint',
                'search_codes', 'settings_switch_hint', 'sending_to_recipient',
                'setup_step_1_of_2', 'setup_step_2_of_2', 'wizard_scan_hint',
                'wizard_enable_hint', 'authorize_next_step_message',
                'authorize_and_continue'):
        if not devanagari.search(hi.get(key, '')):
            errors.append(f'{key} is not translated to Hindi')
    return errors


@case('i18n.activity_locale')
def i18n_activity_locale():
    errors = []
    for src, name in ((INBOX, 'inbox'), (THREAD, 'thread'),
                      (COMPOSE, 'compose'), (CODES, 'codes'),
                      (FORWARD_SETUP, 'forward-setup')):
        if 'attachBaseContext(AppLocale.wrap(newBase))' not in src:
            errors.append(f'{name} does not wrap its context in AppLocale')
    if 'class AppLocale' not in APPLOCALE:
        errors.append('AppLocale helper is missing')
    if 'createConfigurationContext' not in APPLOCALE:
        errors.append('AppLocale does not apply the saved locale to resources')
    return errors


@case('ui.theme_setting')
def ui_theme_setting():
    errors = []
    if 'AppTheme.applyToConfig' not in APPLOCALE:
        errors.append('locale wrapper does not apply theme mode')
    if 'showThemePicker()' not in INBOX:
        errors.append('no theme picker in inbox menu')
    menu = method(INBOX, 'showMenu')
    for stale in ('R.string.new_message', 'R.string.filter_codes', 'R.string.refresh'):
        if stale in menu:
            errors.append('overflow menu still repeats a tab action: ' + stale)
    if 'R.string.theme' not in menu:
        errors.append('overflow menu has no theme item')
    for key in ('theme', 'choose_theme', 'theme_system', 'theme_light', 'theme_dark'):
        if f'name="{key}"' not in STRINGS_EN or f'name="{key}"' not in STRINGS_HI:
            errors.append('missing theme string: ' + key)
    return errors


@case('i18n.hardcoded_ui')
def i18n_hardcoded_ui():
    errors = []
    pattern = re.compile(
        r'(?:setText|setHint|setContentDescription|setTitle|setMessage|'
        r'setPositiveButton|setNegativeButton|setNeutralButton|'
        r'Toast\.makeText)\s*\(\s*"(?:[^"\\]|\\.){3,}"')
    glyphs = ('\\u2039', '\\u22ee', '\\u23f8', '\\u25b6')
    for src, name in ((INBOX, 'inbox'), (THREAD, 'thread'),
                      (COMPOSE, 'compose'), (PANEL, 'codes'),
                      (CODES, 'codes shim'), (SETUP, 'relay setup'),
                      (WORKSPACE, 'workspace')):
        for match in pattern.finditer(src):
            if any(glyph in match.group(0) for glyph in glyphs):
                continue
            errors.append(f'{name} still hardcodes UI text: {match.group(0)[:60]}')
    return errors


@case('i18n.language_switch')
def i18n_language_switch():
    errors = []
    menu = method(INBOX, 'showMenu')
    if 'R.string.language' not in menu:
        errors.append('inbox overflow has no language item')
    if 'AppLocale.toggle(this)' not in menu:
        errors.append('language item does not switch and recreate')
    if 'AppLocale.label(this)' not in menu:
        errors.append('language item does not show the current language')
    if 'toggle(Activity activity)' not in APPLOCALE:
        errors.append('AppLocale has no toggle helper')
    return errors


@case('i18n.no_stripped_edge_spaces')
def i18n_no_stripped_edge_spaces():
    # aapt2 strips unquoted leading/trailing spaces in <string> values, which
    # breaks concatenated prefixes/suffixes like "Authorize " + name.
    errors = []
    raw_re = re.compile(r'<string name="([^"]+)">([^<]*)</string>')
    for label, src in (('en', STRINGS_EN), ('hi', STRINGS_HI)):
        for key, raw in raw_re.findall(src):
            if raw != raw.strip():
                errors.append(f'{label} {key}: unquoted leading/trailing space '
                              'will be stripped by aapt2; wrap value in "..."')
    return errors


def main():
    failures = 0
    for name, fn in CASES:
        errors = fn()
        if errors:
            failures += 1
            print(f'FAIL  {name}')
            for error in errors:
                print(f'        - {error}')
        else:
            print(f'PASS  {name}')
    total = len(CASES)
    if failures:
        print(f'UX CHECK FAILED — {failures}/{total} cases')
        sys.exit(1)
    print(f'UX CHECK PASS — {total} cases '
          '(keyboard, live ticks, contact names, row time, Codes, QR-only, '
          'settings list, theme, a11y, i18n, dialogs)')


if __name__ == '__main__':
    main()
