"""Check phone dispatch and ordered lifecycle evidence in the original SceneBoard ABC.

Run the two injector methods and slices of initLayout with synthetic capabilities.
The remaining evidence is static, ordered within a method. It does not assert that
every handler runs in one branch or infer callback order from file offsets.
"""
from itertools import product
import json

from reference_replay import ROOT, SCENE, check, load, method, run
from trace_abc import imports, method_info


def injector(record, address):
    names = {i: name for i, _, name, _, _ in imports(record)}
    return method(record, address), names


def dispatch():
    dc, dc_names = injector(0x309171, 0x309240)
    main, main_names = injector(0x3092b9, 0x309369)
    for value in (False, True):
        events = []
        calls = {'isPhoneOrPad': lambda _: value, 'init': events.append,
                 'showInfo': lambda _, msg: None}
        dc_names[2] = {'instance': 'BannerVm'}
        run(dc, {}, modules=dc_names, calls=calls, lex={(1, 0): {}},
            start=0x13b82bd, stop=0x13b8371)
        check(events, (['phoneAppMgr'] if value else []) + [
            'BannerVm', 'accountMgr', 'PhoneStatusBarInitiator',
            'PhoneLiveInitiator', 'PhoneNotificationVmInitiator'])
        yield dict(isPhoneOrPad=value, dc=events)
        events = []
        main_names[54] = {'instance': {'isEnabledWorker': value}}
        run(main, {}, modules=main_names, calls={'init': events.append},
            start=0x13b8585, stop=0x13b85e2)
        check(events, ([] if value else [
            'PhoneStatusBarInitiator', 'PhoneNotificationVmInitiator']) + ['PhoneLiveInitiator'])
        yield dict(isEnabledWorker=value, main=events)


def variants():
    bar = injector(0x43f95f, 0x43fa22)
    panel = injector(0x2ce01c, 0x2ce0e7)
    for pocket, short, luoshu, three in product((False, True), repeat=4):
        assignments = []

        def construct(name):
            if not name.endswith('VmInjector'):
                raise ValueError(name)
            return name

        for lines, modules in (bar, panel):
            run(lines, {}, modules=modules, calls={
                'isSingleDisplayPocketFoldDevice': lambda _: pocket,
                'isShortFoldProduct': lambda _: short,
                'isSupportLuoShu': lambda _: luoshu,
                'isThreeFoldProduct': lambda _: three,
                'construct': construct,
                'set': lambda owner, impl: assignments.append((owner, impl)),
            })
        left = 'Pocket' if pocket else 'Hope' if short else 'Phone'
        right = 'Pocket' if pocket else 'Hope' if luoshu else 'ThreeFold' if three else 'Phone'
        banner = ('PocketNotificationBanner' if pocket else
                  'HopeNotificationBanner' if luoshu else 'PhoneBannerNotification')
        check(assignments, [
            ('StatusBarVmInjectorFactory', left + 'StatusBarVmInjector'),
            ('NotificationPanelVmInjectorFactory', right + 'NotificationPanelVmInjector'),
            ('BannerNotificationVmInjectorFactory', banner + 'VmInjector'),
        ])
        yield dict(pocket=pocket, short=short, luoshu=luoshu, three=three, selected=assignments)


def styles():
    keys = ['controlCenter.isNewStyle', 'sceneboard.isNewStyle']
    init = method(0x17543e, 0x175a40)
    reads = [method(0x17543e, mid) for mid in (0x1757d3, 0x175a96)]
    appear = method(0x329a96, 0x329e0d)
    for first, second, pad in product((None, 'true', 'false', '1'), (None, 'true', 'false', '1'), (False, True)):
        values = {k: v for k, v in zip(keys, (first, second)) if v is not None}
        seen = []

        def get(_, key, fallback):
            check(fallback, 'true')
            seen.append(key)
            return values.get(key, fallback)

        def query(index):
            return run(reads[index], {}, modules={33: {}}, calls={'getSync': get})

        registers = {}
        run(init, registers, lex={(0, 0): {}}, start=0xd4b13a, stop=0xd4b15d, calls={
            'isNewStyleOpen': lambda _: query(0), 'isSceneBoardNewStyleOpen': lambda _: query(1)})
        enabled = (None, 'true')
        check(seen, keys if first in enabled else keys[:1])
        initial = check(registers['v3'], first in enabled and second in enabled)
        state = {'isPad': pad, 'isNewStyle': initial}
        run(appear, {'v6': state}, start=0x1431736, stop=0x1431747)
        check(state['isNewStyle'], pad or initial)
        yield dict(overrides=values, reads=seen, pad=pad, selected=state['isNewStyle'])


def layouts():
    lines = method(0x175acc, 0x175cd3)
    names = ('PAD', 'FOLD_EXPANDED', 'NORMAL_PORTRAIT')
    modules = {3: {}, 17: {}, 22: {}, ('local', 2): {s: s for s in names},
               7: {'AFTER_ATTACH_SCREEN': 'after-attach'}}
    for pad, expanded, single, short, n, pc in product((False, True), repeat=6):
        state = {'currentIndex': 'initial', 'isSingleFoldDevice': single,
                 'isShortFoldProduct': short, 'switchToTargetModeCallback': 'switch'}
        effects = []
        calls = {
            'isPad': lambda _: pad,
            'isFoldablePhoneExpandStatusSync': lambda _: expanded,
            'isThreeFoldProductNState': lambda _: n,
            'isHybridSupportPCMode': lambda _: pc,
            'setIsForceEditPageSingleColumn': lambda _, i: effects.append(('edit', i)),
            'registerModeSwitchCallback': lambda _, s, f: effects.append((s, f)),
            'setSingleExpendLayout': lambda _, i: effects.append(('single', i)),
        }
        env = dict(lex={(0, 0): state}, modules=modules, calls=calls)
        run(lines, {}, start=0xd4d13d, stop=0xd4d21c, **env)
        fold = expanded and not single and not n
        expected = 'PAD' if pad or fold and short else 'FOLD_EXPANDED' if fold else 'initial'
        check(state['currentIndex'], expected)
        want = [('edit', expected)] if pad or fold else []
        if not pad:
            # Screen listeners between the two slices are checked statically only.
            run(lines, {}, start=0xd4d304, **env)
            if pc:
                want.append(('after-attach', 'switch'))
            want.append(('single', 'NORMAL_PORTRAIT'))
        check(effects, want)
        yield dict(pad=pad, expanded=expanded, single=single, short=short, n=n, pc=pc,
                   index=expected, effects=effects)


# Only names and offsets are exported. No firmware text or user data.
CHAINS = {
    0x309171: {0x309240: 'isPhoneOrPad PhoneStatusBarInitiator PhoneLiveInitiator PhoneNotificationVmInitiator'},
    0x3092b9: {0x309369: 'isEnabledWorker PhoneStatusBarInitiator PhoneNotificationVmInitiator'},
    0x3b859a: {0x3b87bd: 'StatusBarView'},
    0x441ca4: {
        0x4425f5: 'statusBarLayoutVm statusBarIconListVm settingVM statusbarPaddingVm statusBarAnimVm capsuleListVm viewLayoutRefreshQueue',
        0x442612: 'Stack colorPickerBuilder creatLeftIcons normalRightGroup',
        0x44278b: 'statusBarLayoutVm unInit statusbarPaddingVm',
    },
    0x445df0: {
        0x445f6d: 'onLeftColorChange onRightColorChange onPluginWidthChangeEvent registerHotRegionStateChangeCallback onStatusBarViewShow onStatusBarViewHide registerCallback',
        0x4460c9: 'off onPluginWidthChangeEvent onStatusBarViewShow onStatusBarViewHide unRegisterCallback',
    },
    0x444c96: {
        0x444df8: 'initIcons initEvents',
        0x444e89: 'createStatusBarIconList forEach sortPluginArray leftIcons rightIcons middleIcons',
        0x444fcd: 'recalculateBaseLayout NOTIFICATION_PANEL recalculateBaseLayoutWithoutAnimation',
        0x444e6c: 'eventMgr offAll',
    },
    0x175acc: {0x175cd3: 'isPad isFoldablePhoneExpandStatusSync isMainThread registerScreenPropertyChangeCallbacks isHybridSupportPCMode registerModeSwitchCallback setSingleExpendLayout'},
    0x17543e: {0x175a40: '=isNewStyle isNewStyleOpen isSceneBoardNewStyleOpen setOrCreate'},
    0x329a96: {
        0x329c55: 'createStorageLink =isNewStyle',
        0x329e81: 'Column If',
        0x329be1: 'isNewStyle ifElseBranchUpdateFunction',
        0x329cce: 'h4021',
    },
    0x176d04: {
        0x177a49: 'initUID retryRegisterToggleDataChange initToggleSettingsData initBundleToggleMap refreshRemovedToggleState onToggleDataChange',
        0x17746e: 'isPersist onStart updateDisableState',
        0x177657: 'refreshToggleData equals copy lockResolve',
        0x177489: 'isPersist onStop delete',
        0x1773e7: 'instancePool delete',
    },
    0x17933e: {
        0x17b4a9: 'registerListener subscribe =ControlCenterState registerTransparencyListener onControlCenterStateChanged handleToggleDataChanged onDropdownChanged setLayoutChangeCallback',
        0x17b530: 'Stack loadPrivacySensor loadClickAndSlideUpBackboard loadMainLayout loadHomeGestureBackboard HeadBlurArea',
        0x17b9de: 'unregisterListener unregisterTransparencyListener offAll releaseVolumeChangeCallback unsubscribe off',
    },
    0x30216e: {0x3024c7: 'isEnabledWorker NotificationInitiator'},
    0x32ca8f: {0x32cc94: 'isMainThread NotificationInitiator', 0x32cbac: 'NotificationPanelView'},
    0x2bfe14: {0x2bff21: 'notificationConfigManager notificationIntelligentManager NotificationSubscribeManager NotificationRemindManager NotificationRestoreManager'},
    0x2c575b: {
        0x2c597c: '=factory isFactoryMode registerNtf subscribeChangeEvent',
        0x2c5e43: 'subscribe sleep MAX_RETRY_INTERVAL',
        0x2c5e7d: 'handleQueue add listenerReceiveNtf',
        0x2c5db2: 'filter isNeedRemind updateExistNtf postUpdateNtfEvent remind updateNtfNum',
    },
    0x2db1d2: {
        0x2db6f8: 'listenEvent setLandscapeLayout getListVm init getExposeControllerVm getLazyLoaderVm',
        0x2db74f: 'buildListViewLandscapeHeader buildSnapshot buildHeadBlurArea',
        0x2db789: 'showInfo',
    },
    0x2cdb35: {0x2cdd43: 'PhoneNotificationListVm'},
    0x2e0ba4: {
        0x2e0df8: 'on registerAggregationSwitch',
        0x2e12f4: 'off ntfCacheMap clear unregisterAggregationSwitch',
    },
    0x2d6fca: {0x2d7a42: 'Stack List If'},
    0x2e47d6: {0x2e4a81: 'off STATUS_BAR_DROPDOWN_TOUCH releaseSnapshot'},
    0x2c675d: {
        0x2c6939: 'isTonePlayAllow isVibrationAllow currentUserId getRingSettingsData ancoAudioPlay voipPlayerPlay normalPlayerPlay customPlayerPlay',
        0x2c6b60: 'INTERRUPT_TIME stopByHashCode NOTIFICATION_UPDATE',
    },
    0x2c6f05: {0x2c7051: 'isVibrateSupport getToneHapticsSettings ToneHapticsMode NONE'},
}


def lifecycle():
    target, = [path for i, _, name, _, path in imports(0x329a96) if i == 11 and name == 'h4021']
    check(target.split('&')[-2].split('/')[-1], 'ControlCenterComponent')
    for record, chains in CHAINS.items():
        names = {mid: name for mid, name, *_ in method_info(record)}
        for mid, sequence in chains.items():
            lines = iter(method(record, mid))
            points = []
            for token in sequence.split():
                for pc, op, *args in lines:
                    if (args == [token[1:]] and op == 'lda.str' if token.startswith('=')
                            else token in args and op != 'lda.str'):
                        points.append([token, '0x' + pc, op])
                        break
                else:
                    raise ValueError((hex(record), hex(mid), token))
            yield dict(record=hex(record), method=hex(mid), name=names[mid], points=points)


if __name__ == '__main__':
    proof = dict(source=load(SCENE), dispatch=list(dispatch()), injectors=list(variants()), layouts=list(layouts()), styles=list(styles()),
                 static=list(lifecycle()))
    out = ROOT / 'work/reports/phone.json'
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(proof, indent=2) + '\n', encoding='utf-8')
    print(f"Phone: 4 startup paths, 16 injector sets, 32 styles, 64 layouts, {len(proof['static'])} static method sequences.")
