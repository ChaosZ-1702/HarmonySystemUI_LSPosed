"""Verify the exact SystemUI ABI used by the module against the captured signed APK.

No Android code is executed. The committed TSV records declaring class, receiver,
DEX prototype, access, and code_item / class_def offset. A public lookup can
resolve an inherited member. Entry points must be declared, concrete and match
the static/instance convention used by ModuleEntry.
"""
import argparse
import csv
import hashlib
import io
import re
from collections import defaultdict
from dataclasses import dataclass
from pathlib import Path
from host_dex import APK, ROOT, dexes

JAVA = ROOT / 'app/src/main/java/io/github/chaosz/harmonysystemui/host'
CONTRACT = ROOT / 'reports/host-contract.tsv'
SYS = 'com.android.systemui.'
BAR = SYS + 'statusbar.'
PHONE = BAR + 'phone.'
PIPE = BAR + 'pipeline.'
MOBILE = PIPE + 'mobile.ui.'
DYNAMIC = 'com.hihonor.systemui.dynamicserver.'
DC_VIEW = DYNAMIC + 'view.'
STATUS_PILL = DC_VIEW + 'statuscapsule.HnStatusCapsule'
LIVE_PILL = DC_VIEW + 'dynamiccapsule.Hn'
NC = BAR + 'notification.'
ROWS = NC + 'row.'
COL = NC + 'collection.'
STACK = NC + 'stack.'
CC = SYS + 'controllercenter.'
TILE = SYS + 'qs.tileimpl.'
UIKIT = 'com.hihonor.uikit.'
TOUCH = 'Landroid/view/MotionEvent;'
VIEW = 'Landroid/view/View;'
OBJ = 'Ljava/lang/Object;'
STR = 'Ljava/lang/String;'
ATTACH = '!onAttachedToWindow()V'


def obj(name):
    return 'L' + name.replace('.', '/') + ';'


QS = SYS + 'qs.'
MODEL = obj(QS+'panels.ui.viewmodel.TileViewModel')
TILE_SPEC = obj(QS+'pipeline.shared.TileSpec')
QS_TILE = obj(SYS+'plugins.qs.QSTile')
CTX = 'Landroid/content/Context;'
GRID_ITEM = obj(CC+'views.TileGridItemContainer')

# ! declared instance hook, * declared static hook, + public static method, other methods via getMethod,
# plain names are fields. The TSV also locks every field's exact descriptor.
SPEC = {
    'P1': {
        SYS+'HwSystemUIApplication': '!onCreate()V',
    },
    'P2': {
        BAR+'HwStatusbarContents': ATTACH + """
            mHasCapsuleShown mHasColoredCapsuleShown mIsLargeCapsule mSystemIconArea mIconTint mTintArea
            mClockArea mOperatorNameArea mIsKeyGuard mIsLeftCornerNotch mSystemIconUnstableArea
            mNotchMiddle mCapsuleLeft mCapsuleRight mCapsuleGap mIsCollapsed
            mPhoneStatusBarAnimController mIconAvoidCapsuleAnimController""",
        SYS+'operatorname.HwOperatorNameParentView': 'mOperatorName1 mOperatorName2 mOperatorNameVSim mSatelliteName',
        SYS+'time.HwStatusBarClock': 'mAggregatedVisible mTimeManager mShowSeconds updateCurrentTime()V',
        SYS+'time.TimeManagerImpl': 'mTimeDisplayPrecision',
        SYS+'utils.LazyProvider$SafeProvider': 'get()'+OBJ,
        PHONE+'HwPhoneStatusBarView': f"""
            !onTouchEvent({TOUCH})Z mBarView mPanel mIsConsumeOnlyTouchHelper mIsTouchInCapsuleSet
            mBlockWindowedPanelPullDown mIsTriggerVerticalSwipe mIsTriggerHorizontalSwipe""",
        PHONE+'HnPhoneStatusBarAnimController': 'mHasAndShowCapsule isScaleOrBatteryAnimRunning()Z',
        PHONE+'HnStatusBarIconAvoidCapsuleAnimController':
            'mIsInAlphaAnim mIsInScaleAnim mIsInWidthAnim mIsInWidthAnimButNoScale',
        BAR+'HwSystemIcons': """
            mBatteryView mWifiCombo mStatusIcons mNetIcons mSignalClusterView mNoSim mMobileCombo mStackedMobileIcons mHd
            mCapsuleLeft mCapsuleRight mIsCapsuleShown mIsColoredCapsuleShown mIsOverlay
            mIsInAlphaAnim mIsInScaleAnim mIsInWidthAnim""",
        BAR+'HwSystemIconParentView': 'mIconAreaMore mNetWorkAreaMore',
        BAR+'HnMoreIconLayout': 'mIsInWidthAnim mIsInAlphaAnim',
        SYS+'operatorname.HwOperatorIconParentView': 'mOperatorHdIcon mOperatorHdIcon1 mOperatorHdIcon2',
        PHONE+'HwNotificationIconContainer': 'mMaxIcons mIconWidth !onMeasure(II)V !getDotIconWidth()I',
        PHONE+'NotificationIconContainer': '!calculateIconXTranslations()V',
        SYS+'battery.HwStatusBarBatteryView': """
            mIsInManufacturingState mIsCapsuleExtremeStatus mIsShowLargeCapsule mBatteryContainer mLevel
            mTintColor mIsCharging mIsSuperQuickStatus mIsQuickStatus mInsidePercentView mInsideChargeView
            mInsideSaveView mIsPowerSave mIsPlugged mLastLevel mBatteryStateFlags mBatteryNewStyleImageManager
            mHwBatteryImageSourceManager mOutsideChargeView mOutsideSaveView""",
        SYS+'battery.HwBatteryImageSourceManager': 'mIsWirelessCharge mIsQuickWirelessStatus mIsSuperWirelessStatus',
        BAR+'StatusBarIconView': 'mVisibleState mIcon mCurrentSetColor mNotification mBlocked mNumberBackground mShowsConversation',
        BAR+'ResScalingDrawableWrapper': 'iconId',
        BAR+'SignalUnitNormalView': '',
        BAR+'SignalUnitTelecomView': '',
        BAR+'SignalUnitUCTView': '',
        SYS+'common.shared.model.Icon$Resource': 'res',
        MOBILE+'binder.SignalIconBinder$bind$1$2$1$2$1':
            'emit('+OBJ+'Lkotlin/coroutines/Continuation;)'+OBJ,
        MOBILE+'binder.HnStackedMobileIconBinder':
            '*bind('+obj(MOBILE+'HnSingleBindableStatusBarComposeIconView')
            +obj(MOBILE+'viewmodel.HnMobileIconsViewModel')+obj(MOBILE+'viewmodel.HnStackedMobileIconViewModelImpl')
            +')'+obj(MOBILE+'HnSingleBindableStatusBarComposeIconView$Companion$withDefaultBinding$2'),
        PIPE+'shared.ui.view.ModernStatusBarView': 'binding',
        MOBILE+'HnSingleBindableStatusBarComposeIconView': 'composeView',
        MOBILE+'HnSingleBindableStatusBarComposeIconView$Companion$withDefaultBinding$2':
            '$iconTint getShouldIconBeVisible()Z',
        MOBILE+'viewmodel.HnStackedMobileIconViewModelImpl': 'dualSim$delegate',
        MOBILE+'model.HnDualSim': 'primary secondary',
        PIPE+'mobile.domain.model.SignalIconModel$Cellular': 'carrierNetworkChange showExclamationMark level',
        PIPE+'wifi.ui.view.HnModernStatusBarWifiView': 'hnWifiViewModel',
        PIPE+'wifi.ui.viewmodel.HnWifiViewModel': 'hnWifiIcon',
        PIPE+'wifi.ui.model.HnWifiIcon$Visible': 'icon',
        'androidx.compose.runtime.State': 'getValue()'+OBJ,
        'kotlinx.coroutines.flow.ReadonlyStateFlow': 'getValue()'+OBJ,
    },
    'P3': {
        PHONE+'DesktopDropDownGestureService$1$$ExternalSyntheticLambda3': '!run()V',
        PHONE+'DesktopDropDownGestureService$$ExternalSyntheticLambda0': '!run()V',
        PHONE+'HnPanelViewControllerImpl': """
            setTouchArea(FFF)V mPanelView mIsGoingToSleep mShowingType mBarState mInitialX mInitialY
            mHeightForTouchExpand isTouchingHeadsUpNtf(FF)Z mTouchArea mInitialStatus
            shouldBlockControlCenterCollapseByUpGesture()Z shouldBlockWindowedPanelPullDown(FF)Z
            isNeedToSwitchPanelByPull()Z""",
        PHONE+'HnSwipeSwitchControllerImpl': f"""
            !onInterceptTouchEvent({TOUCH})Z !onTouch({VIEW}{TOUCH})Z !getParams({STR})F !cancelSwipe(F)V
            !tracking(Lcom/android/systemui/utils/WeakHashSet;FFZ)V
            mIsAnimationCancelled mCompensate mTouchSlop mNotificationCenterTrackingStartPosX
            mControlCenterTrackingStartPosX mNotificationCenterViews mControlCenterViews mPhoneAnimParamsMap
            mIsTracking mPanelView mIsMoveInKeyguard mIsLastMoveInKeyguard mIsVerticalSlide
            mIsLongPressForEditTriggered mIsBottomSheetShowingOnDown mIsAnimationPlaying
            mStatusBar mStartShowType mShowType mInitTouchPosX""",
        PHONE+'PanelView': f'!endMotionEvent({TOUCH}FFZ)V !isVelocityToExpand()Z isFullyExpanded()Z isFullyCollapsed()Z',
        PHONE+'NotificationPanelView': f"""
            !initDownStates({TOUCH})V mDozingOnDown
            !flingExpands(FFFF)Z mKeyguardShowing mQsExpansionEnabled mTouchDisabled mIsDownWhenHeadUpPined
            mTracking mPanelClosedOnDown mQsExpansionAnimator mPanelViewControllerEx""",
        PHONE+'StatusBar': 'mState',
    },
    'P4': {
        CC+'HnControlCenterContainer': ATTACH+f"""
            !onInterceptTouchEvent({TOUCH})Z !onTouchEvent({TOUCH})Z
            isEditMode isDragging isResizing isDraggingIndicator isTransitioning mIsSwapFadeRunning
            dragLineIndicatorPosition dragLineDisplayLines gridTilesResult mUnitWidth mUnitHeight
            mMarginBetweenCol mMarginBetweenRow mUnitHeightWidthLabel mMarginBetweenRowWidthLabel
            mTileChangedListener qsPanelViewModel mQsExpansion
            !addChildViews(Ljava/util/List;)V !removeChildViews(Ljava/util/List;)V !clearAllChildViews()V
            !resetGridTilesResult()V !onDetachedFromWindow()V !onConfigurationChanged(Landroid/content/res/Configuration;)V
            !updateGridResult({obj(CC+'views.GridTilesResult')})V""",
        CC+'HnControlCenterContainer$editStateListener$1':
            'this$0 !onStateChanged('+obj(CC+'repository.EditState')+')V',
        QS+'HnPluginFragment$mTileOrderChangedListener$1': 'this$0',
        QS+'HnPluginFragment': 'controlCenterContainer mIsListening mLastHnMode qsPlacementEx !onDestroyView()V !setListening(Z)V',
        QS+'panels.HnQSPanelViewModelImpl': 'mHost mContext tilesInter',
        QS+'QSHostAdapter': 'getUserId()I',
        QS+'pipeline.domain.interactor.CurrentTilesInteractorImpl': 'hnCurrentTilesInteractorEx',
        QS+'pipeline.HnCurrentTilesInteractorImpl': f"""
            mCurrentUser mHnCardFactory getAllTilesMap()Ljava/util/Map;
            isSpecAvailable({STR})Z isBlacklistTile({STR})Z createTile({STR}){QS_TILE}
            getHnMode()Lcom/hihonor/systemui/utils/SystemUiBaseUtil$ModeType;""",
        CC+'HnCardFactory': 'getCardViewController('+STR+')'+obj(CC+'IHnCardViewController'),
        SYS+'plugins.qs.QSTile': 'isAvailable()Z destroy()V setTileSpec('+STR+')V',
        QS+'pipeline.shared.TileSpec$Companion': '+create('+STR+')'+TILE_SPEC,
        QS+'panels.ui.viewmodel.TileViewModel': f'spec tile <init>({QS_TILE}{TILE_SPEC}{CTX})V',
        QS+'QsPlacementImpl': f'createTileGridItemContainerBySpec({CTX}{MODEL}){GRID_ITEM}',
        CC+'views.GridTilesResult': 'maxColumns tiles <init>(IILjava/util/List;)V',
        CC+'views.HnTileGridItem': f'gridItemContainer row col <init>({GRID_ITEM}II)V',
        CC+'views.GridSpan': 'rowSpan colSpan',
        CC+'views.TileGridItemContainer': 'spec tileView tileViewModel hnCardView cleanup()V gridRow gridCol span isEditing isResizing mIsTileDragging mIsAnimatingSnap',
        SYS+'qs.pipeline.shared.TileSpec': 'baseKey()'+STR,
        TILE+'QSTileCardView': """
            mIsCustomTile mLabel mLargeTextView mNormalTextView mSubLabel mNormalSubLabel mLargeSubLabel
            mActiveBg mBigActiveBg mTileBlurBg mBlurBg mIsDownPress mTransitionAnimator mState""",
        TILE+'QSTileBaseView': 'mState mIcon mIconFrame',
        TILE+'QSIconViewImpl': 'mIcon stateRecord',
        TILE+'QSTileImpl$ResourceIcon': 'mResId',
        TILE+'QSTileImpl$AnimationIcon': 'mAnimatedResId mResId',
        TILE+'QSTileImpl$DrawableIconWithRes': 'mId',
        TILE+'dataclass.StateRecord': 'spec state inAnim',
        SYS+'plugins.qs.QSTile$State': 'state isTransient disabledByPolicy spec slash sideViewCustomDrawable iconSupplier icon',
        CC+'HnControlCenterHeader': ATTACH+' mTitle mPluginText mSettingsButton mPowerButton mEditButton mBtnAdd mBtnDone mBtnReset isEditAllowed isUnAvailableState()Z mPanelViewControllerEx mActivityStarter',
        PHONE+'HnPanelViewControllerEx': 'isPanelTracking()Z isSubPanelShow()Z isSwiping()Z',
        SYS+'plugins.ActivityStarter': 'startActivity(Landroid/content/Intent;Z)V',
        SYS+'media.HnControlCenterMediaView': ATTACH+' mFirstTitle mNotPlayingText mSecondTitle mBackground mMusicImage mMediaProgressBar mActionPrev mActionPlayPause mActionNext',
        SYS+'settings.brightness.HnCentralSliderView': ATTACH+' isSliderViewFromDialog mSliderFrame mSlider isMirrorView()Z',
        SYS+'settings.brightness.HnCentralToggleSlider': """
            mIsVertical mEnforcedAdmin mOriRadius mIsGradient mShowBar mShowText setProgressRadius(I)V""",
    },
    'P5': {
        PHONE+'PanelView': f'!onTouchEvent({TOUCH})Z',
        NC+'headsup.HeadsUpTouchHelper': f'!onTouchEvent({TOUCH})Z',
        NC+'HwHeadsUpTouchHelperImpl': f"""
            !setHandleFling({TOUCH}F)V !isCollapseGesture()Z
            mIsTouchOnHeadsUp mWasTriggerTransition mPickedChild mEvent""",
        DC_VIEW+'DynamicCardView': ATTACH+f"""
            mIsAnimatingDismiss mIsMenuContainerVisible mIsTouchInContainer mDynamicStatus
            isKeyguardState$3()Z mDynamicCardRecord mGoogleCardLayout getCardContentView(){VIEW}
            mRemoteView mIsHeadsUp getRoundableState(){obj(NC+'RoundableState')} setMaxRadius(F)V""",
        DC_VIEW+'HnGoogleCardLayout': '',
        DYNAMIC+'record.NotificationDynamicCardRecord': 'dynamicCardView is2x2Card mCustomLockScreenInteraction sbn userId',
        STATUS_PILL: ATTACH+"""
            mUserId mIsControlCapsule mPatternId mEndTextChangeAnimDoing mStartCapsuleTextView mEndCapsuleTextView
            mChronometer mAlphaAnimator mTranslationAnimator mShowAnimSet mDisappearAnimSet mDismissAnimSet""",
        STATUS_PILL+'TextView': 'mCurrentTextView',
        STATUS_PILL+'Set': """
            mIsCapsuleHidedByUser mCurrentShowCapsule mWidthChangeAnimator mExpandCapsuleAnimatorSet
            mCollapseCapsuleAnimatorSet mCapsuleAndStackScaleAnimator""",
        LIVE_PILL+'DynamicCapsuleLayout': """
            !onLayout(ZIIII)V mUserId mIsControlCapsule mIsFull mIsEmpty mIsChargeCapsule mIsChargeNewCapsule
            mLeftTextChangeAnimator mRightTextChangeAnimator mCapsuleType mLeftTextView mRightTextView mRightClock""",
        LIVE_PILL+'DynamicCapsuleSetLayout': """
            mIsCapsuleHidedByUser mIsCapsuleInHidingStateByUser mIsCapsuleStretchAnim mIsAppToCapsule
            getCurrentShowCapsule()"""+obj(LIVE_PILL+'DynamicCapsuleLayout'),
        LIVE_PILL+'CapsuleClockLayout': 'mIsMmssFormat mClockMmss mClockHhmmss',
        COL+'HnNotificationEntry': 'mIsDynamicCard mIsCustomViewNotif mIsForceReinflate',
        STACK+'NotificationStackScrollLayout': ATTACH+' mClearAllInProgress onKeyguard()Z',
        STACK+'SectionHeaderView': 'mLabelView mExpandView',
        NC+'emptyshade.ui.view.EmptyShadeView': 'mEmptyText',
        ROWS+'ExpandableNotificationRow': ATTACH+' !setChildrenExpanded(Z)V',
        ROWS+'HnExpandableNotificationRow': f"""
            !dispatchTouchEvent({TOUCH})Z !onNotificationUpdated()V
            mOnKeyguard mShowingPublic mHideSensitiveForIntrinsicHeight mEntry mIsHeadsUp mRemoved mBackgroundNormal
            mPrivateLayout isSensitive()Z isExpandAnimationRunning()Z
            isPinned()Z isOnlyHeadsUp()Z isHeadsUpAnimatingAway()Z isHeadsUpTransitionRunning()Z
            mNotificationParent mChildrenContainer mNotificationViewStatus mSwipeLayout
            mClipTopAmount mClipBottomAmount mTopOverlap mBottomOverlap isChangingPosition()Z
            isRemoved()Z isDismissed()Z isHeadsUpState()Z areGutsExposed()Z shouldShowPublic()Z
            isUserLocked()Z isChildInGroup()Z isSummaryWithChildren()Z isBundle()Z hasFinishedInitialization()Z
            canViewBeDismissed()Z canViewBeCleared()Z isShadeExpanded()Z isMenuClose()Z
            getRoundableState(){obj(NC+'RoundableState')} setMaxRadius(F)V getActualHeight()I
            areChildrenExpanded()Z notifyHeightChanged(Z)V isExpanded(Z)Z getMaxExpandHeight()I
            getShowingLayout(){obj(ROWS+'NotificationContentView')}""",
        ROWS+'NotificationBackgroundView': """
            mIsFromNotificationCenter mIsHeadsUpShowing mBgIsColorized mIsCustomColor mExpandAnimationRunning
            mIsInteractionDynamicCard mIsShowCardFooter mPressed mHwDrawableAlpha mDrawableAlpha mClipBottomAmount
            mClipTopAmount mTopOverlap mBottomOverlap mActualWidth mActualHeight mTopRadius mBottomRadius""",
        ROWS+'NotificationContentView': f"""
            getMinHeight(Z)I mContainingNotification mNotificationEntry mUserExpanding mAnimationStartVisibleType
            mExpandedRemoteInput mHeadsUpRemoteInput mVisibleType mShownWrapper mContractedChild mExpandedChild mHeadsUpChild
            getVisibleWrapper(){obj(ROWS+'wrapper.NotificationViewWrapper')}""",
        ROWS+'wrapper.NotificationTemplateViewWrapper': 'mRow mView mTitle mHnTitle mText mRightIcon mTime mAppNameText mProgressBar',
        ROWS+'wrapper.NotificationCallTemplateViewWrapper': 'callLayout',
        ROWS+'wrapper.NotificationMediaTemplateViewWrapper': 'mActions',
        ROWS+'wrapper.NotificationMessagingTemplateViewWrapper': 'mTitle mTitleInHeader mMessagingLinearLayout',
        ROWS+'wrapper.NotificationConversationTemplateViewWrapper': 'conversationTitleView messagingLinearLayout',
        ROWS+'wrapper.NotificationCompactHeadsUpTemplateViewWrapper': '',
        ROWS+'wrapper.NotificationCompactMessagingTemplateViewWrapper': 'titleView headerTextSecondary subText',
        ROWS+'wrapper.HnGroupExpandAndTimeWrapper': 'mRow mView',
        ROWS+'wrapper.NotificationHeaderViewWrapper': 'mRow mView mAppNameText mHeaderText mTimeView',
        ROWS+'wrapper.NotificationBigTextTemplateViewWrapper': 'mBigtext',
        ROWS+'wrapper.NotificationProgressTemplateViewWrapper': '',
        ROWS+'wrapper.NotificationBigPictureTemplateViewWrapper': 'mImageView',
        NC+'RoundableState': 'maxRadius',
        COL+'NotificationEntry': 'mSbn mRanking row mRemoteEditImeVisible mDismissState isSeenInShade isCanceled()Z',
        COL+'GroupEntry': 'mSummary mUnmodifiableChildren',
        COL+'HnGroupEntry': '',
        COL+'render.NodeSpecBuilder':
            '!buildNotifNode('+obj(COL+'render.NodeSpecImpl')+obj(COL+'PipelineEntry')+'Ljava/util/Set;)'
            +obj(COL+'render.NodeSpecImpl'),
        COL+'render.NodeSpecImpl': 'children controller parent',
        ROWS+'ExpandableNotificationRowController': 'getView()'+VIEW,
        COL+'coordinator.PreparationCoordinator':
            '!attach('+obj(COL+'NotifPipeline')+')V !inflateRequiredGroupViews('+obj(COL+'GroupEntry')+')V mChildBindCutoff mNotifInflatingFilter',
        COL+'coordinator.PreparationCoordinator$3': 'invalidateList('+STR+')V',
        STACK+'NotificationChildrenContainer': """
            !getMaxAllowedVisibleChildren(Z)I !getMaxAllowedVisibleChildren()I !getMaxContentHeight()I
            !getTopPaddingByState()I mGroupHeader mCurrentHeader mGroupHeaderWrapper mCollapsedHeaderMargin""",
        STACK+'HnNotificationChildrenContainer': """
            !onMeasure(II)V !onLayout(ZIIII)V mChildrenExpanded mIsMinimized mUserLocked isBundle()Z
            hnGroupCollapsedIcons hnGroupExpandAndTime hnGroupExpandAndTimeWrapper
            showingAsLowPriority()Z mContainingNotification mAttachedChildren mUntruncatedChildCount mRealHeight
            mDividers mDividerHeight mHnDividerHeight mNotificationLeftPadding mNotificationRightPadding""",
        UIKIT+'hnswipelayout.widget.HnSwipeLayout': '!processHandRelease(FFZ)V !expandEmptyBottomViewSurface()V',
        ROWS+'HnSwipeLayoutRow': """
            mVelocityThreshold setVelocityThreshold(I)V isSwipeEnabled()Z isEmptyBottomView()Z
            getIsEmptyBottomViewSpringBackEnabled()Z getIsBtnBottomViewSpringBackEnabled()Z mDragDistance mWillOpenPercentAfterClose close()V
            getDragEdge()Lcom/hihonor/uikit/hnswipelayout/widget/HnSwipeLayout$DragEdge; mIsTouched
            expandEmptyBottomViewSurface()V""",
        COL+'ShadeListBuilder$$ExternalSyntheticLambda7': '!run()V f$0',
        COL+'ShadeListBuilder$$ExternalSyntheticLambda1': '!compare('+OBJ+OBJ+')I',
        COL+'ShadeListBuilder': 'mNotifComparators mTopLevelComparator mNotifList',
        COL+'PipelineEntry': 'attachState asListEntry()'+obj(COL+'ListEntry'),
        COL+'ListEntry': 'getRepresentativeEntry()'+obj(COL+'NotificationEntry'),
        COL+'ListAttachState': 'section',
        COL+'listbuilder.NotifSection': 'comparator',
    },
    'P6': {
        SYS+'animation.HnQSRollUpAnimController': """
            !buildAnimator()V mIsAnimating mIsLandScape mRollUPBreakState mRollCurrentTime
            mScrollYOnExpandStart mIsIn mRollUPAnimState mHnControlCenterScrollView
            mVerticalRollingAnimator mRollMaxTime""",
        SYS+'animation.rollup.RollingAnimator': 'mIsExpand mFiledList',
        SYS+'animation.rollup.RollingField': """
            mIndex mAlphaStartTime mTranslateStartTime mScaleStartTime mStartAlphaValue mEndAlphaValue
            mStartScaleValue mEndScaleValue mAlphaInterpolator mScaleInterpolator mTranslateInterpolator
            mAlphaDuration ScaleXDuration ScaleYDuration translateYDuration delayAlpha delayScaleX
            delayScaleY delayTranslateY""",
    }
}


@dataclass(frozen=True)
class Entry:
    dex: str
    offset: int
    flags: int
    signature: str


def read(path):
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    with (ROOT / 'snapshot/inventory.tsv').open(encoding='utf-8', newline='') as f:
        host = next(r for r in csv.DictReader(f, delimiter='\t')
                    if r['workspace_path'] == APK.relative_to(ROOT).as_posix())
    if host['sha256'] != digest:
        raise ValueError('Host fingerprint differs from inventory')
    return digest


def index(path):
    parents = {}
    classes = {}
    members = defaultdict(dict)
    bodies = {}
    for dexname, dex in dexes(path):
        for at, owner, parent, flags, body in dex.definitions():
            if owner in classes:
                raise ValueError('Duplicate class '+owner)
            parents[owner] = parent
            classes[owner] = Entry(dexname, at, flags, owner)
            bodies[owner] = (dex, body)
    # Read class_data_item definitions, including parents in a different DEX.
    needed = {obj(cls) for items in SPEC.values() for cls in items}
    for target in list(needed):
        while target in parents:
            target = parents[target]
            if target in needed:
                break
            needed.add(target)
    for owner in bodies.keys() & needed:
        dex, body = bodies[owner]
        for kind, signature, flags, code in dex.members(body):
            name = signature.split('->', 1)[1]
            if kind == 'field':
                name = name.split(':', 1)[0]
            members[owner][name] = Entry(classes[owner].dex, code, flags, signature)
    return parents, classes, members


def contract(path):
    digest = read(path)
    parents, classes, members = index(path)
    data = io.StringIO()
    writer = csv.writer(data, delimiter='\t', lineterminator='\n')
    writer.writerow(('part','receiver','lookup','dex','offset','flags','definition'))
    errors = []
    fields = set()
    hooks = set()
    count = 0
    for part, specs in SPEC.items():
        for receiver, text in specs.items():
            for spec in text.split() or ['']:
                is_hook = spec.startswith(('!','*'))
                static = spec.startswith(('*','+'))
                name = spec.lstrip('!*+')
                is_method = '(' in name
                key = obj(receiver)
                if name:
                    if not is_hook:
                        while key in parents and name not in members[key]:
                            key = parents[key]
                    entry = members[key].get(name)
                else:
                    entry = classes.get(key)
                if entry is None:
                    errors.append(f'missing {receiver} {spec}')
                    continue
                if name and bool(entry.flags & 8) != static:
                    errors.append('wrong static flag '+entry.signature)
                if is_method and not is_hook and not entry.flags & 1:
                    errors.append('not public '+entry.signature)
                if is_hook and (entry.flags & 0x500 or not entry.offset):
                    errors.append('no executable DEX code '+entry.signature)
                if is_hook:
                    hooks.add(entry.signature)
                fields.add(name.split('(')[0])
                mode = ('public-static' if static and not is_hook else 'static-hook' if static else 'hook' if is_hook else 'public'
                        if is_method else 'field' if name else 'class')
                writer.writerow((part,receiver,mode,entry.dex,hex(entry.offset) if entry.offset else '-',
                                 hex(entry.flags),entry.signature))
                count += 1
    # Guard against adding a Java lookup without documenting a matching contract.
    strings = set()
    for f in JAVA.glob('*.java'):
        strings.update(re.findall(r'"(m[A-Z][\w$]+|\$[\w$]+)"',f.read_text(encoding='utf-8')))
    if strings-fields:
        errors.append('Untracked host members '+', '.join(sorted(strings-fields)))
    if errors:
        raise ValueError('\n'.join(errors))
    return data.getvalue(), count, len(hooks), digest


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk',type=Path,default=APK)
    parser.add_argument('--export',type=Path,help='Write a separate candidate TSV for review')
    args = parser.parse_args()
    report, count, hooks, sha = contract(args.apk)
    if args.export:
        args.export.parent.mkdir(parents=True,exist_ok=True)
        with args.export.open('x',encoding='utf-8',newline='') as f:
            f.write(report)
    else:
        expected = CONTRACT.read_text(encoding='utf-8')
        if expected != report:
            import difflib
            print(''.join(difflib.unified_diff(expected.splitlines(True),report.splitlines(True),
                                                'pinned','observed',n=1)))
            raise SystemExit('ABI drift, do not enable on this build')
    print(f'Checked {count} definitions including {hooks} hook targets in SystemUI {sha[:12]}.')
