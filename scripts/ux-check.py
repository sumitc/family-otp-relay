#!/usr/bin/env python3
"""UX regression suite for both app pages (Live, People) and their dialogs.

Source-level checks are deliberate: the APK has no instrumentation tests and
no emulator is available. Each case maps to a user-visible behaviour that has
broken before, so a future edit fails the build instead of shipping silently.
"""
import re
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent
MAIN = (ROOT / 'source/com/familyrelay/local/MainActivity.java').read_text()
CODES = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/CodesActivity.java').read_text()
SETUP = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/RelaySetup.java').read_text()
INBOX = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/InboxActivity.java').read_text()
THREAD = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/ThreadActivity.java').read_text()
COMPOSE = (ROOT / 'app/src/main/java/com/familyrelay/local/sms/ComposeActivity.java').read_text()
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


def method(src, name):
    """Return the full body of `void name(...) { ... }` including braces."""
    match = re.search(
        r'\b(?:private|protected|public)\s+(?:void|[A-Z]\w*)\s+' +
        re.escape(name) + r'\s*\([^)]*\)\s*\{', src)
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


def card_block(body, card):
    start = body.index(f'LinearLayout {card} = this.column();')
    end = body.index(f'choices.addView((View){card}', start)
    return body[start:end]


def parse_strings(text):
    """Map a string resource file's names to its values."""
    root = ET.fromstring(text)
    return {node.attrib['name']: node.text or '' for node in root.findall('string')}


def builders(src):
    out = []
    for match in re.finditer(r'new AlertDialog\.Builder', src):
        end = src.find('.create()', match.start())
        if end >= 0:
            out.append(src[match.start():end + len('.create()')])
    return out


def input_dialogs():
    """Return (method name, method body, builder chain) for input dialogs."""
    out = []
    for name in ('editProfile', 'pasteQr', 'testDetector'):
        body = method(MAIN, name)
        chains = [chain for chain in builders(body) if '.setView(' in chain]
        if not chains:
            raise AssertionError(f'{name}: no AlertDialog with a custom view')
        out.append((name, body, chains[0]))
    return out


# --- People page -----------------------------------------------------------

@case('people.card_order')
def people_card_order():
    body = method(MAIN, 'people')
    errors = []
    specs = [
        ('show', 'SHOW QR', 'to receive OTPs', 'showSub',
         ('this.qrImage(me)', '"Create my QR"')),
        ('scan', 'SCAN QR', 'to forward OTPs', 'scanSub',
         ('\\uD83D\\uDCF7',)),
    ]
    for card, title, subtitle, var, content in specs:
        block = card_block(body, card)
        first_add = next((line.strip() for line in block.splitlines()
                          if '.addView(' in line), '')
        if title not in first_add:
            errors.append(f'{card}: first child must be the title "{title}", '
                          f'got: {first_add or "<none>"}')
        p_title = block.find(f'"{title}"')
        p_sub = block.find(f'"{subtitle}"')
        p_sub_add = block.find(f'{var});', p_sub)
        p_content = min((pos for token in content
                         if (pos := block.find(token, p_title)) >= 0),
                        default=-1)
        if p_title < 0 or p_sub < 0 or p_sub_add < 0:
            errors.append(f'{card}: missing title, subtitle or subtitle addView')
        elif not (p_title < p_sub < p_sub_add < p_content):
            errors.append(f'{card}: expected title > subtitle > content order; '
                          f'positions {p_title}/{p_sub}/{p_sub_add}/{p_content}')
        if re.search(rf'\b{card}\.setGravity\(17\)', block):
            errors.append(f'{card}: card is vertically centred, title drifts '
                          'into the middle')
    return errors


@case('people.qr_inline')
def people_qr_inline():
    body = method(MAIN, 'people')
    errors = []
    if 'this.qrImage(me)' not in body:
        errors.append('SHOW QR no longer renders the QR inline')
    if '"Enlarge"' not in body or 'this.showQr()' not in body:
        errors.append('tapping the inline QR must still enlarge it')
    if '"My contact QR"' not in body:
        errors.append('inline QR needs a content description')
    return errors


@case('people.compact_rows')
def people_compact_rows():
    body = method(MAIN, 'registeredPeople')
    errors = []
    for token in ('person.setOrientation(0)', 'actions.setOrientation(0)',
                  'this.actionButton(', 'this.dp(48)'):
        if token not in body:
            errors.append(f'compact row lost {token}')
    helper = method(MAIN, 'actionButton')
    if 'setContentDescription' not in helper:
        errors.append('compact actions lost their content descriptions')
    if 'ACCENT_SOFT' not in helper or 'ACCENT' not in helper:
        errors.append('compact actions lost the theme colours')
    if '"Forward here"' in body:
        errors.append('legacy full-width "Forward here" button returned')
    return errors


@case('people.icon_actions')
def people_icon_actions():
    body = method(MAIN, 'registeredPeople')
    errors = []
    for glyph in ('\\u23F8', '\\u25B6', '\\uD83D\\uDDD1'):
        if glyph not in body:
            errors.append(f'missing compact icon glyph {glyph}')
    if body.count('\\u25B6') < 2:
        errors.append('play must cover both Forward here and resume')
    for stale in ('"Pause"', '"On"', '"Fwd"', '"Bin"', '"||"', '">"',
                  '"->"', '\\u2192', '\\u2715'):
        if stale in body:
            errors.append(f'action must not use this glyph or word: {stale}')
    return errors


@case('people.no_rules_section')
def people_no_rules_section():
    body = method(MAIN, 'registeredPeople')
    errors = []
    for stale in ('FORWARDING RULES', 'Save allowed senders',
                  'Allowed senders (blank = all)',
                  'Choose allowed senders', 'Forwarding settings'):
        if stale in body:
            errors.append(f'confusing rules section returned: {stale}')
    switches = re.findall(r'new Switch\(', body)
    if len(switches) > 1:
        errors.append('unexpected extra Switch control in People')
    if switches and '"Show contact names"' not in body:
        errors.append('name-display toggle lost its label')
    return errors


@case('people.detector_divider')
def people_detector_divider():
    body = method(MAIN, 'registeredPeople')
    errors = []
    if 'this.divider()' not in body:
        errors.append('missing divider before secondary tools')
    if '"Try offline detector"' not in body:
        errors.append('offline detector link is missing')
    lines = body.splitlines()
    divider = None
    detector = None
    for i, line in enumerate(lines):
        if 'this.divider()' in line:
            divider = i
        if '"Try offline detector"' in line:
            detector = i
    if divider is None or detector is None or detector <= divider:
        errors.append('detector must come after the divider')
    return errors


# --- Live page -------------------------------------------------------------

@case('live.single_next_action')
def live_single_next_action():
    body = method(MAIN, 'live')
    errors = []
    primaries = re.findall(
        r'this\.(?:button|actionButton)\("([^"]+)",\s*(?:"[^"]*",\s*)?true,',
        body)
    expected = ['Create my QR', 'Scan contact QR']
    if primaries != expected:
        errors.append(f'guided actions changed: {primaries} != {expected}')
    if 'new Switch(' in body or 'Forwarding settings' in body:
        errors.append('Live gained a standalone toggle or settings popup')
    if 'this.activity();' not in body:
        errors.append('Live lost its inline activity log')
    return errors


@case('live.status_header')
def live_status_header():
    body = method(MAIN, 'live')
    errors = []
    for token in ('"Forwarding on"', '"Forwarding paused"',
                  'this.inlineInfo(', '"To "',
                  '"New OTPs only. Manage in People."'):
        if token not in body:
            errors.append(f'status header lost {token}')
    return errors


@case('live.inline_link')
def live_inline_link():
    body = method(MAIN, 'live')
    errors = []
    if 'this.link("change setting"' not in body:
        errors.append('Live has no "change setting" link')
    if 'this.tab = "People";' not in body:
        errors.append('"change setting" does not open the People tab')
    link_add = body.find('heading.addView((View)change')
    heading_add = body.find('status.addView((View)heading)')
    if link_add < 0 or heading_add < 0 or link_add > heading_add:
        errors.append('link must be in the status header row, not below it')
    for stale in ('this.actionButton(', 'this.button("Pause forwarding"',
                  'this.button("Turn on forwarding"', '\\u23F8', '\\u25B6'):
        if stale in body:
            errors.append(f'Live still has a second forwarding control: {stale}')
    helper = method(MAIN, 'link')
    if 'LINK_BLUE' not in helper or 'Paint.UNDERLINE_TEXT_FLAG' not in helper:
        errors.append('link must use the blue underlined style')
    if not re.search(r'private static (?:final )?int LINK_BLUE', MAIN):
        errors.append('link colour is not defined')
    return errors


@case('live.no_page_title')
def live_no_page_title():
    body = method(MAIN, 'live')
    errors = []
    if 'this.text("Live"' in body or 'setTitle(' in body:
        errors.append('Live has a redundant big page title')
    return errors


# --- Dialogs: "action button vanishes after typing" class ------------------

@case('dialog.input_has_actions')
def dialog_input_has_actions():
    errors = []
    dialogs = input_dialogs()
    if len(dialogs) != 3:
        errors.append(f'expected 3 input dialogs, found {len(dialogs)}')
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
        errors.append('dialogs do not resize for the keyboard; action buttons '
                      'can be pushed off screen while typing')
    if 'window.setSoftInputMode(' not in PROTECT:
        errors.append('UiProtection.show does not apply the soft-input mode')
    if 'dialog.show()' not in PROTECT:
        errors.append('UiProtection.show no longer shows the dialog')
    if 'dialog.show()' in MAIN:
        errors.append('a dialog bypasses UiProtection.show')
    return errors


@case('dialog.validation_keeps_button')
def dialog_validation_keeps_button():
    errors = []
    for name, body, _ in input_dialogs():
        if 'getButton(-1).setOnClickListener' not in body:
            errors.append(f'{name}: validation must use a custom action '
                          'listener so invalid input keeps the dialog open')
        catches = [m.group(1) for m in re.finditer(
            r'catch\s*\([^)]*\)\s*\{([^{}]*)\}', body)]
        if name in ('editProfile', 'pasteQr'):
            if not catches:
                errors.append(f'{name}: no input validation branch')
            for catch in catches:
                if 'dismiss(' in catch or 'render()' in catch:
                    errors.append(f'{name}: a validation error hides the dialog')
                if 'setError(' not in catch:
                    errors.append(f'{name}: a validation error gives no inline hint')
        if name == 'testDetector' and 'result.setText(' not in body:
            errors.append('testDetector: no visible result for typed input')
    return errors


@case('dialog.no_hiding_or_watcher')
def dialog_no_hiding_or_watcher():
    errors = []
    if re.search(r'setVisibility\s*\(\s*View\.(GONE|INVISIBLE)', MAIN):
        errors.append('a view can be hidden mid-flow; buttons must stay visible')
    if 'addTextChangedListener' in MAIN or 'TextWatcher' in MAIN:
        errors.append('a text watcher can mutate the form while typing')
    return errors


# --- Registration starts forwarding ---------------------------------------

@case('contact.auto_enable')
def contact_auto_enable():
    body = method(MAIN, 'confirmContact')
    errors = []
    for token in ('this.store.addContact(contact);',
                  'this.store.select(contact.phone);',
                  'this.autoEnable();', '"Authorize and forward"',
                  'Turns on forwarding to this person.',
                  'Carrier charges apply.'):
        if token not in body:
            errors.append(f'authorize flow lost {token}')
    auto = method(MAIN, 'autoEnable')
    for token in ('this.pendingAutoEnable = true;',
                  '"android.permission.RECEIVE_SMS"',
                  '"android.permission.SEND_SMS"',
                  'this.finishAutoEnable();'):
        if token not in auto:
            errors.append(f'autoEnable lost {token}')
    finish = method(MAIN, 'finishAutoEnable')
    if 'this.store.setEnabled(true);' not in finish:
        errors.append('registration does not actually enable forwarding')
    if 'RelayNotifications.refresh' not in finish:
        errors.append('auto-enable does not refresh the status notification')
    result = method(MAIN, 'onRequestPermissionsResult')
    if ('this.pendingAutoEnable' not in result or
            'this.finishAutoEnable();' not in result):
        errors.append('permission grant does not finish automatic enable')
    return errors


# --- Navigation and startup ------------------------------------------------

@case('nav.two_tabs')
def nav_two_tabs():
    errors = []
    if 'new String[]{"Live", "People"}' not in MAIN:
        errors.append('navigation is no longer exactly Live + People')
    if 'store.contacts().isEmpty() ? "People" : "Live"' not in MAIN:
        errors.append('first run must open People until a contact is added')
    return errors


# --- Codes OTP hub --------------------------------------------------------

@case('codes.otp_hub')
def codes_otp_hub():
    errors = []
    body = method(CODES, 'renderRelay')
    for key in ('create_my_qr', 'scan_contact_qr', 'pick_from_contacts',
                'paste_qr_text'):
        if f'R.string.{key}' not in body:
            errors.append(f'Codes hub is missing setup action: {key}')
    if 'store.otpEvents()' not in body:
        errors.append('Codes hub has no compact OTP activity log')
    if 'ScanActivity.class' not in CODES + SETUP:
        errors.append('QR scan does not open the scanner')
    return errors


@case('codes.read_only')
def codes_read_only():
    errors = []
    body = method(CODES, 'row')
    if 'copy(code.code)' not in body:
        errors.append('tapping a code must copy it')
    if 'delete' in body.lower():
        errors.append('Codes rows must not delete provider messages')
    if 'SmsRepository.codes' not in CODES:
        errors.append('Codes must read from the system provider')
    return errors


# --- Accessibility and font scaling ----------------------------------------

@case('a11y.touch_targets')
def a11y_touch_targets():
    errors = []
    helper = method(MAIN, 'actionButton')
    for token in ('setMinimumWidth(this.dp(48))', 'setMinimumHeight(this.dp(48))',
                  'this.dp(48), this.dp(48)'):
        if token not in helper:
            errors.append(f'icon action lost {token}')
    if 'this.dp(46)' in MAIN or 'this.dp(38)' in MAIN:
        errors.append('relay shell still has a sub-48dp interactive target')
    if 'Tokens.dp(this, 38)' in CODES:
        errors.append('Codes glyphs are still 38dp')
    for src, name in ((COMPOSE, 'compose'), (THREAD, 'thread')):
        if re.search(r'LayoutParams\([^)]*Tokens\.dp\(this, 40\)', src):
            errors.append(f'{name} still fixes a control at 40dp')
    return errors


@case('a11y.descriptions')
def a11y_descriptions():
    errors = []
    for token in ('R.string.turn_on_notifications',
                  'R.string.open_relay_settings'):
        if token not in INBOX:
            errors.append(f'inbox is missing {token}')
    if 'setContentDescription((CharSequence)"Enlarge my QR")' not in MAIN:
        errors.append('QR enlarge has no accessible label')
    if 'setContentDescription((CharSequence)"Scan a contact QR")' not in MAIN:
        errors.append('scan card has no accessible label')
    if 'R.string.download_picture_message' not in THREAD:
        errors.append('pending picture has no download label')
    return errors


@case('a11y.talkback_rows')
def a11y_talkback_rows():
    errors = []
    for src, name in ((INBOX, 'inbox row'), (CODES, 'codes row'),
                      (THREAD, 'message row')):
        if 'Accessibility.hideChildren(' not in src:
            errors.append(f'{name} does not collapse child labels')
    if 'IMPORTANT_FOR_ACCESSIBILITY_NO' not in THREAD:
        errors.append('picture view is still announced when hidden')
    return errors


@case('a11y.font_scale')
def a11y_font_scale():
    errors = []
    for src, name in ((INBOX, 'inbox'), (THREAD, 'thread'),
                      (COMPOSE, 'compose'), (CODES, 'codes')):
        if not re.search(r'setMinimumHeight\(Tokens\.dp\(this, 48\)\)', src):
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
        # Order can differ for natural word order; names and counts must match.
        if sorted(fmt.findall(value)) != sorted(fmt.findall(hi.get(key, ''))):
            errors.append(f'{key} format arguments differ across locales')
    return errors


@case('i18n.hindi_strings')
def i18n_hindi_strings():
    errors = []
    hi = parse_strings(STRINGS_HI)
    devanagari = re.compile(r'[\u0900-\u097f]')
    for key in ('messages', 'new_message', 'codes_and_forwarding',
                'forwarding_on', 'copy', 'send', 'language'):
        if not devanagari.search(hi.get(key, '')):
            errors.append(f'{key} is not translated to Hindi')
    return errors


@case('i18n.activity_locale')
def i18n_activity_locale():
    errors = []
    for src, name in ((INBOX, 'inbox'), (THREAD, 'thread'),
                      (COMPOSE, 'compose'), (CODES, 'codes')):
        if 'attachBaseContext(AppLocale.wrap(newBase))' not in src:
            errors.append(f'{name} does not wrap its context in AppLocale')
    if 'class AppLocale' not in APPLOCALE:
        errors.append('AppLocale helper is missing')
    if 'createConfigurationContext' not in APPLOCALE:
        errors.append('AppLocale does not apply the saved locale to resources')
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
                      (COMPOSE, 'compose'), (CODES, 'codes'),
                      (SETUP, 'relay setup')):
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
          '(Live, People, Codes, a11y, i18n, dialogs)')


if __name__ == '__main__':
    main()
