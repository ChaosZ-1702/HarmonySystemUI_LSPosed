"""Compare generated Java gesture decisions with the original phone ABC, without device data.

Run tools/test.py first. Calls that would animate, report, remove or announce are captured.
The right-to-left slice starts after logging and the optional menu-setup side effect.
"""
import csv
import json
import itertools
from functools import lru_cache

from reference_replay import run, method, check, load, SCENE, COMMON, ROOT, UNDEFINED

OUT = ROOT / 'work/reports'
SWIPE = 0x2e72cf


@lru_cache(None)
def code(at):
    return method(SWIPE, at)


def constants():
    config = {}
    run(code(0x2e7506), {}, modules={('local', 0): config, 25: {}},
        calls={'springCurve': lambda _, *parameters: parameters}, start=0x133d3ab, stop=0x133d448)
    return check(config, {'SWIPE_SPEED': 750, 'SWIPE_DISTANCE': 5,
                          'SWIPE_ANIMATION_CURVES': (0, 1, 228, 23),
                          'SWIPE_LEFT_CRITICAL': 12, 'SWIPE_RIGHT_PERCENT': .5})


@lru_cache(None)
def allowed(mask):
    notice = {'isOngoing': bool(mask & 2), 'isRemoveAllowed': not mask & 1}
    return run(code(0x2e78a6), {'v3': {'ntf': notice}},
               calls={'isMoreBrief': lambda _: bool(mask & 8), 'isLiveView': lambda _: bool(mask & 4)})


@lru_cache(None)
def distance(landscape):
    return run(code(0x2e7c68), {}, modules={5: {'instance': {'isLandscape': landscape}}})


def compare(config):
    lex = {(0, 0): config}
    with (OUT / 'notification.tsv').open(encoding='utf-8') as file:
        source = list(csv.DictReader(file, delimiter='\t'))
    methods = {True: code(0x2e7a1f), False: code(0x2e7a3c)}
    check(len(source), 6144)
    counts = {'REMOVE': 0, 'MENU': 0, 'RESET': 0}
    for case in source:
        menu, mask, dx, width = map(int, [case['menu'], case['mask'], case['dx'], case['width']])
        view = {'offsetX': dx, 'itemWidth': width, 'menuWidth': menu,
                'startOffsetX': -menu if case['opened'] == 'true' else 0}
        land = case['landscape'] == 'true'
        decisions = []
        calls = {
            'isRemoveAllowed': lambda _: allowed(mask),
            'getRemoveOffsetXThreshold': lambda _: distance(land),
            'addDelNtfForHaReport': lambda *_: None,
            'sendEventByResource': lambda *_: None,
            'getDeleteOffset': lambda _, right: width if right else -width,
            'getRemoveDuration': lambda *_: 0,
            'reportNtfSlipLeftRight': lambda *_: None,
            'remove': lambda *_: decisions.append('REMOVE'),
            'update': lambda _, offset, __: decisions.append('MENU' if offset else 'RESET')
        }
        view['rightToLeftSwipeRemoveThreshold'] = run(code(0x2e7cdc), {'v3': view}, calls=calls)
        regs = {'v5': view, 'v6': dx, 'v7': 0} if dx > 0 else {'v7': view, 'v8': dx, 'v10': 0}
        run(methods[dx > 0], regs, calls=calls, lex=lex, start=None if dx > 0 else 0x133cada,
            modules={0: {'instance': {}}, 4: {'RIGHT_SLIDE_DELETE': 1, 'LEFT_SLIDE_DELETE': 2}})
        if decisions != [case['choice']]:
            raise ValueError((case, decisions))
        if dx < 0:
            check(run(code(0x2e7c11), {'v3': view}, calls=calls), case['choice'] == 'REMOVE')
        counts[case['choice']] += 1
    return counts


def feedback():
    """Run the full phone drag feedback method. The vibration service is a recorder."""
    cases = {}
    count = fired = 0
    with (OUT / 'notice-feedback.tsv').open(encoding='utf8', newline='') as file:
        for sample in csv.DictReader(file, delimiter='\t'):
            key = tuple(sample[k] for k in ('landscape','menu','banner','mask'))
            land, menu, banner, mask = key
            row = cases.setdefault(key, {'menuWidth':int(menu), 'needVibrate':True,
                                         'vmInjector':{'scene':int(banner == 'true')}})
            row['offsetX'] = int(sample['dx'])
            events = []
            run(code(0x2e7c85), {'v6':row}, modules={19:{'BANNER':1}, 22:{}}, calls={
                'getRemoveOffsetXThreshold': lambda _: distance(land == 'true'),
                'isRemoveAllowed': lambda _: allowed(int(mask)),
                'startVibration': lambda _, name, usage: events.append((name,usage)),
            })
            check(events, [('haptic.drag','physicalFeedback')] if sample['cue'] == 'true' else [])
            fired += len(events)
            count += 1
    return check(dict(steps=count, sequences=len(cases), cues=fired),
                 dict(steps=1024, sequences=128, cues=8))


def durations(config):
    cases = []
    for dx, speed in itertools.product((0, 75, 280, 550), (-2100, 0, 749, 750, 1500)):
        ms = run(code(0x2e79ab), {'v7': 30 + dx, 'v8': 30, 'v9': speed}, lex={(0, 0): config},
                 modules={'Math': {}}, calls={'abs': lambda _, a: abs(a), 'min': lambda _, a, b: min(a, b)})
        expected = min(400, dx / speed * 1000 if speed >= 750 else dx)
        check(ms, expected)
        cases.append([dx, speed, ms])
    return cases


def metrics():
    """Replay the phone's text, clock, and large-icon builder slices with no notification data."""
    with (OUT / 'notice-metrics.tsv').open(encoding='utf8', newline='') as file:
        values = {k: int(v) for k, v in next(csv.DictReader(file, delimiter='\t')).items()}
    with (ROOT / 'reports/resources.tsv').open(encoding='utf8', newline='') as file:
        resources = {int(row['id'], 16): row for row in csv.DictReader(file, delimiter='\t')
                     if row['package'] == SCENE and row['config'] == '2' and row['type'] == '18'}

    captures = {}

    def dim(ref, name, field, unit):
        row = resources[ref['id']]
        check(ref, {'id': int(row['id'], 16), 'type': 10002, 'params': [],
                    'bundleName': 'com.ohos.sceneboard', 'moduleName': 'phone_sceneboard'})
        check(row['name'], name)
        check(row['value'], str(values[field]) + unit)
        captures[field] = row['id']
        return values[field]

    def draw(record, addr, start, end):
        events = {}
        def call(name):
            return lambda _, v: events.update({name: v})
        run(method(record, addr), {}, start=start, stop=end,
            modules={'Text': {}, 'Image': {}, 'FontWeight': {'Medium': 500, 'Regular': 400}},
            calls={name: call(name) for name in
                   ('fontWeight', 'fontSize', 'lineHeight', 'maxFontScale', 'width', 'height',
                    'borderRadius', 'flexShrink')})
        return events

    content = 0x2d5002
    style = {}
    run(method(0x2c2129, 0x2c221f), {'v6': style}, stop=0x128295c, modules={1: {'instance': {}}},
        calls={'getNumber': lambda _, obj: dim(obj, 'ntf_item_padding_start_end', 'padding', 'vp')})
    check(style['ITEM_PADDING'], values['padding'])
    config = {}
    run(method(0x2c1640, 0x2c1734), {'v22': config}, start=0x12811ff, stop=0x1281217)
    check(config, {'ITEM_CONTENT_SINGLE_LINE': 1, 'ITEM_CONTENT_MAX_LINE_PHONE': values['max_lines']})

    for mid, name, field, key in [(0x2d5bf7, 'ntf_title_font_size', 'title', 'titleFontSize'),
                                   (0x2d5c88, 'ntf_text_line_height_fp', 'line', 'titleLineHeight')]:
        program = method(content, mid)
        for privacy in (None, UNDEFINED, {key: None}, {key: UNDEFINED}):
            dim(run(program, {}, lex={(0, 0): {'privacyVm': privacy}}), name, field, 'fp')
        for override in (0, 11, 23):
            check(run(program, {}, lex={(0, 0): {'privacyVm': {key: override}}}), override)

    check(draw(content, 0x2d50dd, 0x12d9644, 0x12d9662)['fontWeight'], values['title_weight'])
    check(draw(content, 0x2d5117, 0x12d947a, 0x12d9498)['fontWeight'], values['body_weight'])
    body = draw(content, 0x2d5117, 0x12d94c5, 0x12d9507)
    dim(body['fontSize'], 'ntf_title_font_size', 'body', 'fp')
    dim(body['lineHeight'], 'ntf_text_line_height_fp', 'line', 'fp')
    time = draw(0x2dc9a6, 0x2dca51, 0x12fa283, 0x12fa2bf)
    dim(time['fontSize'], 'ntf_app_time_font_size', 'time', 'fp')
    check(time['maxFontScale'], 1)
    image = draw(content, 0x2d552b, 0x12db8fb, 0x12db979)
    dim(image['width'], 'ntf_right_icon_size', 'thumbnail', 'vp')
    check(image['height'], image['width'])
    dim(image['borderRadius'], 'ntf_item_right_icon_radius', 'radius', 'vp')
    check(image['flexShrink'], 0)

    source = load(COMMON)
    widths = []
    for scale in (.75, 1, 1.25, 1.5):
        run(method(0x43414, 0x436b9), {'v0': {}, 'v1': 'width', 'v2': scale},
            start=0x16d748, stop=0x16d75e, calls={'width': lambda _, v: widths.append(v)})
        check(widths[-1], values['app'] * scale)
    return {'metrics': values, 'resources': captures, 'icon_widths': widths, 'icon_source': source}


def main():
    sha = load(SCENE)
    settings = constants()
    decisions = compare(settings)
    data = {'source': sha, 'swipe': settings, 'distance': [distance(False), distance(True)],
            'allowed': [allowed(i) for i in range(16)], 'results': decisions, 'duration': durations(settings),
            'feedback': feedback(), 'template': metrics()}
    (OUT / 'notice-source.json').write_text(json.dumps(data, indent=2)+'\n', encoding='utf-8')
    print('P5: Java and ASM agree on', sum(decisions.values()), 'releases,', decisions,
          'and', len(data['duration']), 'durations,', data['feedback'], 'and phone metrics passed.')


if __name__ == '__main__':
    main()
