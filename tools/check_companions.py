"""Reproduce cross-package SystemUI evidence on the archived PTP-AN10 build.

Read-only. Uses the official Android aapt2 and the repository's DEX reader. No
SystemUI code is executed. Report only structural facts, never active device state.
"""
import argparse
import csv
import hashlib
import json
import re
import subprocess
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path

from build import exe, sdk_tools, sdk_run
from host_dex import ROOT, dexes
from host_trace import lines

OUT = ROOT / 'work/reports'
HOST = 'SystemUI.apk'
DEX = {
    # DEX index, code_item offset (hex), expected owner and method, ordered references.
    # A class definition and a DEX code_item are never compared in the same address space.
    'framework-graphics.jar': [
        (1, 0x764, 'ColorMatrix.setSaturation', '->reset(', '(0.213)', '(0.715)', '(0.072)')],
    'framework-magic.jar': [
        (1, 0x3e6e14, 'HnIconVectorDrawable.getHnConstantState', '->fwHnIconDrawable:', '->getConstantState('),
        (1, 0x4e25cc, 'HnIconVectorDrawable.getConstantState', 'v0 = 0', 'return v0'),
        (1, 0x3e67dc, 'HnIconVectorDrawableUtils.inflateHnIcon', '->getXml(', 'VectorDrawable;->inflate('),
        (1, 0x2d06ac, 'HwCfgFilePolicy.getCfgFile', '->getCfgFile(')],
    'services.jar': [
        (2, 0x272f14, 'DeviceStateToLayoutMap.<init>', '->getConfigurationFile('),
        (2, 0x272ec8, 'DeviceStateToLayoutMap.getConfigurationFile',
         'displayconfig/hn_display_layout_configuration.xml', '->getCfgFile(', '->exists(',
         'displayconfig/display_layout_configuration.xml', '->getCfgFile('),
        (2, 0x273038, 'DeviceStateToLayoutMap.loadLayoutsFromConfig',
         '->isFoldable(', 'if v3 == 0 goto 00273276', '->isOutFoldDevice(',
         'if v3 == 0 goto 00273080', 'goto 00273276', '->isDefaultDisplay(', '->isIsDefault(',
         '->isEnabled(', '->createDisplayLocked('),
        (2, 0x2d4c58, 'Display.read', "'defaultDisplay'", '->setDefaultDisplay(',
         "'isDefault'", '->setIsDefault('),
        (2, 0x27532c, 'DisplayDeviceConfig.create',
         'msc.config.fold_disp', 'msc.config.multi_display_type', '->createWithoutDefaultValues('),
        (2, 0x2753c0, 'DisplayDeviceConfig.createWithoutDefaultValues',
         '->getProductDirectory(', '->getVendorDirectory('),
        (2, 0x2753f4, 'DisplayDeviceConfig.createWithoutDefaultValues',
         '->loadConfigFromDirectory(', '->loadConfigFromDirectory('),
        (2, 0x2755a4, 'DisplayDeviceConfig.loadConfigFromDirectory',
         "'id_%d'", '->getConfigFromSuffix(', '0xbfffffffffffffff', '&=', "'%d'", '->getConfigFromSuffix(',
         "'port_%d'", '->getConfigFromSuffix('),
        (2, 0x275480, 'DisplayDeviceConfig.getConfigFromSuffix',
         'display_%s.xml', '/displayconfig/%s', '->getCfgFile(', '->isFile(', '->initFromFile(',
         "'displayconfig'", '->initFromFile('),
        (2, 0x4ab130, 'NotificationManagerService.checkDisqualifyingFeatures',
         '->isUidSystemOrPhone(', '->isListenerPackage(', '->isFgsOrUij(', '->getNotificationCount(',
         'v13 = 50', '->registerOverCountQuota('),
        (3, 0x401ae4, 'VibratorManagerService.performHapticFeedbackInternal', '->shouldIgnoreHapticFeedback('),
        (3, 0x3f696c, 'VibrationSettings.shouldIgnoreVibration', '->IGNORED_BACKGROUND:',
         '->IGNORED_FOR_SETTINGS:', '->IGNORED_FOR_RINGER_MODE:')],
    'services-magic.jar': [
        (1, 0x601060, 'HwStatusBarManagerService.collapsePanels', '/StatusBarManagerService;->collapsePanels('),
        (1, 0x6010a4, 'HwStatusBarManagerService.expandNotificationsPanel',
         '/StatusBarManagerService;->expandNotificationsPanel(')],
    'androidx.window.extensions.jar': [
        (1, 0x17014, 'WindowExtensionsProvider.getWindowExtensions', '->hasWindowExtensionsEnabled(',
         'WindowExtensionsImpl;-><init>(', 'DisabledWindowExtensions;-><init>(')],
    'androidx.window.sidecar.jar': [
        (1, 0x3eb18, 'SidecarProvider.getSidecarImpl', '->isWindowExtensionsEnabled(', '->getSidecarInterface('),
        (1, 0x3eb78, 'SidecarProvider.isWindowExtensionsEnabled', '->hasWindowExtensionsEnabled(')],
    'honor.androidx.window.extensions.jar': [
        (1, 0x3e84, 'WindowExtensionsEx.init', 'WindowExtensionsEx;-><init>('),
        (1, 0x3e24, 'WindowExtensionsEx.getActivityEmbeddingManager', '->mActivityEmbeddingManager:')],
    'HnSystemUISharedLib.jar': [
        (1, 0xe94d4, 'HnSystemUiProxy.onStatusBarTouchEvent', 'ISystemUiProxy;->onStatusBarTouchEvent('),
        (1, 0xe8f34, 'HnSystemUiProxy.expandNotificationPanel', 'ISystemUiProxy;->expandNotificationPanel(')],
    'HnLauncher6.apk': [
        (1, 0x3be164, 'SystemUiProxy.onStatusBarTouchEvent', 'HnSystemUiProxy;->onStatusBarTouchEvent('),
        (1, 0x3bdd18, 'SystemUiProxy.expandNotificationPanel', 'HnSystemUiProxy;->expandNotificationPanel('),
        (3, 0x28911c, 'NoticeControlManager.getServiceIntent',
         'com.hihonor.action.ACTION_DESKTOP_DROP_DOWN', "'com.android.systemui'"),
        (3, 0x289318, 'NoticeControlManager.startNoticeControlMove', '->isConnected(', '->firstMove('),
        (3, 0x289234, 'NoticeControlManager.continueNoticeControlMove', '->isConnected(', '->move('),
        (3, 0x289288, 'NoticeControlManager.endNoticeControlMove', '->isConnected(', '->end(')],
    'DeviceControlCenter.apk': [
        (1, 0x3be2e8, 'ControlCenterFrameworkService.onBind', 'Binder;-><init>('),
        (1, 0x3be33c, 'ControlCenterFrameworkService.onCreate', '->bindRecommendFwkService('),
        (1, 0x412834, 'SuperDevicePluginImpl.addSuperDevice', '->removeAllViews(', '->VERSION_2:',
         '->mViewGroup:', '->mOnClickListener:', '->initCardView('),
        (1, 0x413a98, 'SuperDevicePluginImpl.onResize', '->handleTypeChanged('),
        (1, 0x412288, 'SuperDevicePluginImpl.isDeviceShow', '->hiddenDeviceIds:'),
        (1, 0x4139f8, 'SuperDevicePluginImpl.onPrivacyAgreementChanged', '->mIsWifiEnable:',
         '->mIsBlueEnable:', '->mIsAccountLogin:', '->mIsDeviceAgree:', '->notifyCardTipsChanged('),
        (1, 0x413768, 'SuperDevicePluginImpl.onDestoryView', '->cancelResizeAnimation(',
         '->removeAllViews(', '->mViewGroup:', '->mOnClickListener:')],
    'HnAOD.apk': [
        (1, 0x1cd034, 'AODService.onStartCommand', 'ApSolutionUtil;->p(', 'AODPolicy;->c('),
        (1, 0x1fae58, 'DozeService.onDreamingStarted', 'DreamService;->onDreamingStarted('),
        (1, 0x1faf58, 'DozeService.onDreamingStopped', 'DreamService;->onDreamingStopped(')],
    HOST: [
        (2, 0x485838, 'HnSwipeSwitchControllerImpl.onTouch',
         'MotionEvent;->getX(', 'haptic.desktop.page_long_press', '->setHwVibrator(',
         '->setTrackingStartPos(', '->mCompensate:',
         '->mNotificationCenterViews:', '->calculateNotificationCenterAlpha(', '->tracking(',
         '->mControlCenterViews:', '->tracking(', '->mNotificationCenterViews:', '->tracking(',
         '->mControlCenterViews:', '->tracking('),
        (2, 0x4875fc, 'HnSwipeSwitchControllerImpl.tracking',
         '->mShowType:', 'reversedTrackingProportion', '->ignoreAlphaAnim(',
         '->setViewAlpha(', '->setTranslationX(', '->ignoreAlphaAnim(',
         'widthProportion', '->setTranslationX(', '->setViewAlpha(', '->setTranslationX('),
        (2, 0x779378, 'HnSwipeSwitchControllerImpl.ignoreAlphaAnim',
         '->getId(', '0x7f0a0b03', '->getId(', '0x7f0a037f'),
        (2, 0x3e7998, 'ExpandableNotificationRow.getShowingLayout',
         '->shouldShowPublic(', '->mPublicLayout:', '->mPrivateLayout:'),
        (2, 0x401224, 'NotificationContentView.updateShownWrapper',
         '->getVisibleWrapper(', '->mShownWrapper:', '->onContentShown(', '->onContentShown('),
        (2, 0x3fcc10, 'NotificationContentView.getVisibleWrapper', '->mVisibleType:', '->getVisibleWrapper('),
        (2, 0x3fcc30, 'NotificationContentView.getVisibleWrapper',
         '->mHeadsUpWrapper:', '->mExpandedWrapper:', '->mContractedWrapper:'),
        (2, 0x4214e0, 'NotificationViewWrapper.wrap', '0x10205fa',
         'NotificationBigPictureTemplateViewWrapper;-><init>(', 'NotificationBigTextTemplateViewWrapper;-><init>(',
         'NotificationMessagingTemplateViewWrapper;-><init>(', 'NotificationConversationTemplateViewWrapper;-><init>(',
         'NotificationCallTemplateViewWrapper;-><init>(', 'NotificationCompactHeadsUpTemplateViewWrapper;-><init>(',
         'NotificationCompactMessagingTemplateViewWrapper;-><init>(',
         'NotificationProgressTemplateViewWrapper;-><init>(', 'NotificationDecoratedCustomViewWrapper;->hasCustomView(',
         'NotificationDecoratedCustomViewWrapper;-><init>(', 'NotificationTemplateViewWrapper;-><init>(',
         'NotificationMediaTemplateViewWrapper;-><init>(', 'NotificationHeaderViewWrapper;-><init>('),
        (2, 0x420bac, 'NotificationTemplateViewWrapper.resolveTemplateViews',
         '0x102057a', '->mRightIcon:', '0x1020016', '->mTitle:', '0x10203c7', '->mHnTitle:',
         '0x102061c', '->mText:', '0x102063d', '->mTime:', '0x1020266', '->mAppNameText:',
         '0x102000d', '->mProgressBar:'),
        (2, 0x41d9f0, 'NotificationBigPictureTemplateViewWrapper.resolveViews', '0x1020294', '->mImageView:'),
        (2, 0x41dca4, 'NotificationCallTemplateViewWrapper.resolveViews', '->callLayout:', '0x1020266', '->appName:'),
        (2, 0x41dde4, 'NotificationCompactMessagingTemplateViewWrapper.resolveViews',
         '0x1020016', '->titleView:', '0x10203ba', '->headerTextSecondary:', '0x10203b8', '->subText:'),
        (2, 0x41e250, 'NotificationConversationTemplateViewWrapper.resolveViews',
         '->getMessagingLinearLayout(', '->messagingLinearLayout:', '0x1020311', '->conversationTitleView:'),
        (2, 0x41ff1c, 'NotificationMessagingTemplateViewWrapper.<init>', '0x10203ba', '->mTitleInHeader:'),
        (2, 0x41ff9c, 'NotificationMessagingTemplateViewWrapper.resolveViews',
         '->getMessagingLinearLayout(', '->mMessagingLinearLayout:'),
        (2, 0x41fcdc, 'NotificationMediaTemplateViewWrapper.resolveViews', '0x1020462', '->mActions:', '->mSeekBarView:'),
        (2, 0x41f1cc, 'NotificationHeaderViewWrapper.resolveHeaderViews',
         '0x10203b8', '->mHeaderText:', '0x1020266', '->mAppNameText:', '0x102063d', '->mTimeView:'),
        (2, 0x42b9a4, 'NotificationChildrenContainer.calculateDesiredHeader',
         '->showingAsLowPriority(', '->mGroupHeader:', '->mChildrenExpanded:', '->mUserLocked:', '->getHnGroupCollapsedIcons('),
        (2, 0x421490, 'NotificationViewWrapper.honorWrapper', '0x10202e5', 'GroupCollapsedIconsWrapper;-><init>(',
         '0x10204c6', 'HnGroupExpandAndTimeWrapper;-><init>('),
        (2, 0x4275c0, 'HnNotificationChildrenContainer.setHnGroupExpandAndTime', '->hnGroupExpandAndTime:',
         '->setOnClickListener(', '->honorWrapper(', '->hnGroupExpandAndTimeWrapper:', '->addView('),
        (4, 0x11454c, 'HeadsupCardFactory.modifyRemoteViewLayout',
         '->isPromotedOngoing(', '->isOverseaCallStyle(', 'HnGoogleCardLayout;-><init>(', '->addView(',
         '->mRemoteView:', '->mGoogleCardLayout:'),
        (4, 0x146f40, 'DynamicCardView.getCardContentView', '->mDynamicCardRecord:',
         '->mContentContainer:', '->getChildAt(', '->getChildAt('),
        (4, 0x147f70, 'DynamicCardView.onAttachedToWindow', '->onAttachedToWindow(', '->mIsHeadsUp:',
         '->isKeyguardState$3(', '->mDynamicCardRecord:', '->sbn:', '->getNotification('),
        (4, 0x1538b8, 'HnDynamicCapsuleLayout.onLayout',
         '->getMeasuredWidth(', '->getMeasuredHeight(', '->mCornerRadius:', '->getLayoutDirection('),
        (4, 0x159c64, 'HnDynamicCapsuleSetLayout.getCurrentShowCapsule', '->findViewById('),
        (4, 0x1641a8, 'HnStatusCapsule.onAttachedToWindow', '->onAttachedToWindow(', '->runEndTextChangeAnimation('),
        (2, 0x41db84, 'NotificationBigTextTemplateViewWrapper.resolveViews', '0x1020295', '->mBigtext:'),
        (2, 0x20d93c, 'QsTileExImpl.createTileView',
         'HwBigIconTileView;-><init>(', 'QSIconViewImpl;-><init>('),
        (2, 0x25c48c, 'QSTileBaseView.handleStateChanged', 'QSTileBaseView;->mState:',
         'QSTile$State;->state:', '->setClickable(', '->setIcon(', '->setTint(', '->updateState('),
        (2, 0x25dd2c, 'QSTileCardView.handleStateChanged',
         'QSTileBaseView;->handleStateChanged(', 'QSTile$State;->state:', 'QSTileCardView;->mState:I'),
        (2, 0x29741c, 'QSTileViewModelAdapter$Companion.mapState',
         'v3 = 0', 'QSTileState;->icon:', 'QSTileImpl$DrawableIconWithRes;-><init>(', 'QSTileImpl$ResourceIcon;->get(',
         'QSTileImpl$AnimationIcon;-><init>(', 'QSTile$State;->icon:', '->getLegacyState(',
         'QSTile$State;->state:', 'iput v3,v7 Lcom/android/systemui/plugins/qs/QSTile$State;->isTransient:'),
        (2, 0x2607f0, 'QSTileImpl$AnimationIcon.<init>',
         'invoke v0,v2', 'iput v1,v0'),
        (2, 0x25b4b4, 'QSIconViewImpl.setIcon', 'QSTile$State;->iconSupplier:', 'QSTile$State;->icon:',
         '0x7f0a0c5b', '->getTag(', '->setImageDrawable(', 'invoke v0,v4,v1', 'StateRecord;->copyFrom('),
        (2, 0x2642e0, 'StateRecord.copyFrom', 'StateRecord;->spec:', 'StateRecord;->state:'),
        (2, 0x326a44, 'ISystemUiProxy$Stub.onTransact', "'expandNotificationPanel'",
         '->verifyCallerAndClearCallingIdentityPostMain(', 'MotionEvent;->CREATOR:', '->readTypedObject(',
         '->enforceNoDataAvail(', 'return v'),
        (2, 0x2a0e14, 'OverviewProxyService$2$$ExternalSyntheticLambda2.run', '->handleSystemKey('),
        (2, 0x453610, 'CentralSurfacesCommandQueueCallbacks.handleSystemKey',
         '->panelsEnabled(', '->isDeviceInteractive(', '->mShowing:', '->mOccluded:', '->isCurrentUserSetup('),
        (2, 0x4560c4, 'DesktopDropDownGestureService$1.firstMove',
         '->mActualDownY:', '->offsetLocation(', '->mActualDownY:', '->offsetLocation('),
        (2, 0x4562e0, 'DesktopDropDownGestureService$1.move', '->mActualDownY:', '->offsetLocation(', '->post('),
        (2, 0x455fc4, 'DesktopDropDownGestureService$1.end',
         '->mActualDownY:', '->offsetLocation(', '->post(', '->makeActionUpEvent('),
        (2, 0x455f54, 'DesktopDropDownGestureService$1$$ExternalSyntheticLambda3.run',
         'PhoneStatusBarView;->onTouchEvent(', 'PhoneStatusBarView;->onTouchEvent(', '->recycle('),
        (2, 0x455e70, 'DesktopDropDownGestureService$$ExternalSyntheticLambda0.run',
         'PhoneStatusBarView;->onTouchEvent(', '->recycle('),
        (2, 0x20bcb0, 'QsPlacementImpl.createTileGridItemContainerBySpec', 'TileGridItemContainer;-><init>('),
        (2, 0x562aa8, 'SuperDevicePanelController.isSupportSuperDevice$1',
         'msc.super_device.capability_level', "'0'", '->split('),
        (2, 0x562a50, 'SuperDevicePanelController.isAvailable', '->isSupportSuperDevice$1(', '->isUserOwner:'),
        (2, 0x562fd8, 'SuperDevicePanelController.updateView$1$1',
         '->isVertFoldOuterScreen(', '->registerPlugin(', '->isUserOwner:', '->init(', '->addSuperDevice('),
        (2, 0x562f80, 'SuperDevicePanelController.removeSuperDeviceLayout', '->onDestoryView('),
        (2, 0x5637c0, 'SuperDevicePluginManagerImpl.onPluginConnected', '->mSuperDevicePlugin:'),
        (2, 0x563854, 'SuperDevicePluginManagerImpl.onPluginDisconnected', '->mSuperDevicePlugin:',
         'SuperDevicePanelViewImpl;->mSuperDevicePlugin:'),
        (1, 0x68becc, 'LocalAodDisplayController$1.onChange',
         'hn_fold_display_mode_prepare', 'com.hihonor.aod.action.QUIT_AOD'),
        (1, 0x68eb50, 'HnDozeDisplayModule$mDisplayModeObserver$1.onChange',
         'hn_fold_display_mode_prepare', 'com.hihonor.aod.action.QUIT_AOD'),
        (2, 0x62bf88, 'HnKeyguardViewMediatorImpl.onFinishedGoingToSleepPre',
         '->enableFullScreenAod(', 'FullScreenAodAnimationStateMediator;->onFinishedGoingToSleep('),
        (2, 0x62cb18, 'HnKeyguardViewMediatorImpl.onStartedWakingUpPre',
         'FullScreenAodAnimationStateMediator;->onStartedWakingUp('),
        (2, 0x31dd20, 'HnCentralSliderView.onFinishInflate', 'haptic.common.limit_light', 'haptic.common.limit_medium'),
        (2, 0x31d8a0, 'HnCentralSliderView.onTouchEvent', '->isSliderViewFromDialog:', '->isMirrorView(',
         '->isEnabled(', '->callOnClick(', 'HnCentralToggleSlider;->onTouchEvent('),
        (4, 0x1b8570, 'HnCentralSlider.setProgressRadius', '->mOriRadius:', '->mOriRadius:', '->mRadiusX:',
         '->mRadiusY:', '->invalidate('),
        (2, 0x31e5d4, 'HnCentralToggleSlider.onTouchEvent', '->mEnforcedAdmin:', '->isEnabled(',
         'VolumeCentralSlider;->onTouchEvent('),
        (2, 0x31a26c, 'HnBrightnessController.setEnforcedAdmin', '->getCurrentUserId(', "'no_config_brightness'",
         '->checkIfRestrictionEnforced(', '->setEnforcedAdmin('),
        (2, 0x31a124, 'HnBrightnessController.onClickIcon', '->showAutoModeTips(', '->onBrightnessModeChange('),
        (2, 0x31a3e0, 'HnBrightnessController.updateAutoMode', '->isAutoModeOn(', '->getSeekBarProgress(',
         '->setAutoMode('),
        (2, 0x31cecc, 'HnBrightnessSliderView.updateBrightnessGradient', '->mIsSunlightMode:',
         '->setGradientColor(', '->setGradient(', '->isPressed(', '->mIsMirror:', 'Toast;->show('),
        (2, 0x29d240, 'QsVolumeContainer.setSliderEnabled', '->mSlider:', '->setEnabled(', '->setClickable('),
        (2, 0x29f1a4, 'QsVolumeController.onProgressChanged', '->getImpliedLevel(',
         '->setAudioSharingAndMusicVolume(', 'VolumeDialogController;->setStreamVolume('),
        (2, 0x5b30c0, 'VolumeDialogControllerImpl$VC.displaySafeVolumeWarning', 'v0 = 14', '->obtainMessage(',
         '->sendToTarget('),
        (2, 0x5b32a0, 'VolumeDialogControllerImpl$W.handleMessage', '->mCallbacks:', '->onShowSafetyWarning('),
        (2, 0x5b24e0, 'VolumeDialogControllerImpl$C.onShowSafetyWarning', '->post('),
        (2, 0x5b2050, 'VolumeDialogControllerImpl$C$$ExternalSyntheticLambda3.run', '->onShowSafetyWarning('),
        (2, 0x77bfcc, 'QsVolumeController$4.onShowSafetyWarning', 'return'),
        (2, 0x5b4870, 'VolumeDialogControllerImpl.scheduleTouchFeedback',
         '->currentTimeMillis(', '->mLastToggledRingerOn:'),
        (2, 0x5b3dc8, 'VolumeDialogControllerImpl.updateRingerModeInternalW',
         '->ringerModeInternal:', 'v0 = 2', '->mLastToggledRingerOn:', 'v2 = 1000L',
         '->getUserId(', 'v0 = 5', '->playSoundEffect('),
        (2, 0x5b6818, 'VolumeDialogImpl$8.onShowSafetyWarning', '->mSafetyWarningLock:', '->mSafetyWarning:',
         'VolumeDialogImpl$7;-><init>(', '->mSafetyWarning:', 'AlertDialog;->show(', '->recheckH('),
        (1, 0x6ec150, 'HnControlCenterMediaView.bindButtonCommon', '0x7f082021', '0x7f082016',
         '0x7f08201c', '->getPlaybackState(', '->isPlayingState(', '0x7f082017', '0x7f060d9d',
         '->setTint(', '->setAutoMirrored(', '->setAutoMirrored(', '->setImageDrawable(',
         '->setContentDescription(', '->setEnabled(', '->setEnabled(', '->setOnClickListener('),
        (1, 0x6ecc94, 'HnControlCenterMediaView.resetButtons', '->resetAction(', '0x7f08201c',
         '->setImageDrawable(', '->setEnabled(', '->setOnClickListener('),
        (1, 0x78e7f0, 'HwOperatorNameParentView.onFinishInflate',
         '->mOperatorName1:', '->mOperatorName2:', '->mOperatorNameVSim:', '->mSatelliteName:'),
        (2, 0x572cc8, 'HwHorizontalScrollTextView.onMeasure',
         '->mOperatorNameWidth:', '->onMeasure(', '->mCachedEllipsizedWidth:'),
        (2, 0x4a013c, 'HwPhoneStatusBarView.onAttachedToWindow', '->findViewById(', '->mBarView:'),
        (2, 0x49f418, 'HwPhoneStatusBarView.onTouchEvent', '->mBlockWindowedPanelPullDown:',
         '->mIsTriggerVerticalSwipe:', '->mIsTriggerHorizontalSwipe:', '->mIsTouchInCapsuleSet:',
         '->onTouchEvent(', '->mIsConsumeOnlyTouchHelper:'),
        (2, 0x570fd0, 'HwStatusBarClock$$ExternalSyntheticLambda0.get', 'Dependency;->get('),
        (2, 0x5715b0, 'HwStatusBarClock.updateCurrentTime',
         '->mTimeManager:', '->get(', '->mShowSeconds:', '->formatAmAndPm(', '->setText('),
        (2, 0x571a6c, 'TimeManagerImpl.formatAmAndPm', '->getDateTime('),
        (2, 0x571b44, 'TimeManagerImpl.<init>', "'clock_seconds'", '->getIntForUser(', '->mTimeDisplayPrecision:'),
        (2, 0x571d10, 'TimeManagerImpl.registerTimeDisplayPrecisionChangeCallback',
         '->mTimeDisplayPrecisionChangeCallbackList:', '->mTimeDisplayPrecision:', '->onTimeDisplayPrecisionChange('),
        (2, 0x5714ec, 'HwStatusBarClock.onTimeDisplayPrecisionChange',
         '->mShowSeconds:', '->unRegisterTimeMinuteChangeCallback(', '->registerTimeSecondChangeCallback(',
         '->unRegisterTimeSecondChangeCallback(', '->registerTimeMinuteChangeCallback('),
        (2, 0x571610, 'TimeManagerImpl$1.handleMessage', '->mTimeMinuteChangeCallbackList:',
         '->onTimeChange(', '->mIsScreenOn:', '->updateNextTimeMinute(', '->mTimeSecondChangeCallbackList:',
         '->onTimeChange(', '->mIsScreenOn:', '->updateNextTimeSecond('),
        (2, 0x571760, 'TimeManagerImpl$2.onChange', '->mTimeDisplayPrecision:', '->onTimeDisplayPrecisionChange('),
        (1, 0x799240, 'DarkIconDispatcher.getTint', '->isInArea(', '->DEFAULT_TINT_COLORS:'),
        (1, 0x799098, 'DarkIconDispatcher.isInArea', '->isEmpty(', '->getLocationOnScreen(',
         '->getWidth(', '->left:', '->max(', '->min(', '->top:', '->getWidth('),
        (2, 0x3359d4, 'HwStatusbarContents.onDarkChanged',
         '->mIconTint:', '->mTintArea:', 'Rect;->set(', '->refreshTint('),
        (2, 0x336424, 'HwStatusbarContents.refreshTint',
         '->updateTintWithArea(', '->getTint(', '->mTintColor:', '->updateTintWithArea('),
        (2, 0x5731a0, 'TintUtil.updateTintWithArea',
         '->getChildAt(', '->updateTintWithArea(', '->getTint(', '->setImageTintList(', '->getTint(', '->setTextColor('),
        (2, 0x34d7b0, 'StatusBarIconView.refreshAreaTint', '->getTint(', '->setImageTintList(', '->setDecorColor('),
        (2, 0x514d28, 'ModernStatusBarView.onDarkChangedWithContrast',
         '->getTint(', '->getInverseTint(', '->onIconTintChanged(', '->onDecorTintChanged('),
        (2, 0x502bac, 'HnSingleBindableStatusBarComposeIconView$Companion$withDefaultBinding$2.onIconTintChanged',
         '->$iconTint:', '->updateState('),
        (2, 0x5024b4, 'HnSingleBindableStatusBarComposeIconView$Companion$withDefaultBinding$1$$ExternalSyntheticLambda0.invoke',
         '->getValue(', '->intValue('),
        (2, 0x503ae0, 'HnStackedMobileIconBinder$bind$2$1$2$$ExternalSyntheticLambda0.invoke',
         '->LocalContentColor:', 'Function0;->invoke(', 'ColorKt;->Color('),
        (2, 0x502b64, 'HnSingleBindableStatusBarComposeIconView$Companion$withDefaultBinding$2.getShouldIconBeVisible',
         '->$shouldBeVisible:', '->invoke('),
        (2, 0x5039d4, 'HnStackedMobileIconBinder$$ExternalSyntheticLambda0.invoke', '->isStackable:', '->getValue('),
        (2, 0x503d50, 'HnStackedMobileIconBinder$bind$2$1$2$1.invokeSuspend', '->isStackable:', '->collect('),
        (2, 0x503ccc, 'HnStackedMobileIconBinder$bind$2$1$2$1$1.emit', '->composeView:', '->setVisibility('),
        (2, 0x501bb4, 'HnStackedMobileIconKt$$ExternalSyntheticLambda1.invoke',
         '->ivPrimarySignal:', '->setImageResource(', '->ivSecondarySignal:', '->setImageResource('),
        (2, 0x4a41c4, 'HwStatusBarIconController$NotchDarkIconManager.checkOverflow',
         '->mStatusIcons:', '->removeView(', '->mStatusIconsMore:', '->addView(',
         '->mNetworkAreaIcons:', '->removeView(', '->mNetworkAreaIconsMore:', '->addView('),
        (2, 0x4a3fa8, 'HwStatusBarIconController$NotchDarkIconManager.checkFreeSpace',
         '->mNetworkAreaIconsMore:', '->removeView(', '->mNetworkAreaIcons:', '->addView(',
         '->mStatusIconsMore:', '->removeView(', '->mStatusIcons:', '->addView('),
        (2, 0x339730, 'HwSystemIconParentView.onFinishInflate',
         '->mNetWorkAreaMore:', '->mIconAreaMore:'),
        (2, 0x337c5c, 'HwStatusbarContents.updateStatusIconsVisibility',
         '->mHasAndShowCapsule:', '->getAvoidLeftAndRight(', '->mCapsuleLeft:', '->mCapsuleRight:',
         '->mCapsuleGap:', 'HnStatusBarIconAvoidCapsuleAnimController;->setCapsuleArea(',
         'HwSystemIconParentView;->setCapsuleArea(', '->mHasCapsuleShown:'),
        (2, 0x33e364, 'HwSystemIcons.setCapsuleArea', '->mIsCapsuleShown:', '->mIsOverlay:',
         '->mCapsuleLeft:', '->mCapsuleRight:', '->updateWifiLeftViewAlphaByCapsule('),
        (2, 0x3f287c, 'HnExpandableNotificationRow.isOnlyHeadsUp', '->isHeadsUp(',
         '->isPanelExpandedShadeMode(', '->isOnKeyguard('),
        (2, 0x3ef944, 'ExpandableOutlineView.setMaxRadius', 'RoundableState;->setMaxRadius('),
        (2, 0x3f59ec, 'HnExpandableNotificationRow.updateRoundRect', '->mTopRadius:', '->mBottomRadius:',
         '->setBackgroundNormalRectBottom(', 'NotifContainerLayout;->setRectBottom('),
        (2, 0x4bfae4, 'PanelView.onTouchEvent', '->initMovementEvent(', '->setHandleFling(', '->endMotionEvent('),
        (2, 0x4b4c00, 'NotificationPanelView.flingToHeight',
         '->isTouchOnHeadsUp(', '->isCollapseGesture()', '->snooze(', '->handleHeadsUpFling('),
        (2, 0x3b9e80, 'HeadsUpTouchHelper.onTouchEvent',
         '->initMovementEvent(', '->setHandleFling(', '->endMotion('),
        (2, 0x3ba218, 'HeadsUpTouchHelper.endMotion',
         '->isTouchOnHeadsUp(', '->isCollapseGesture()', '->snooze(', '->handleHeadsUpFling('),
        (2, 0x36f844, 'HwHeadsUpTouchHelperImpl.isCollapseGesture',
         '->mdragDistance:', '->getCurrentVelocity$2(', '(-50)', '(-100)'),
        (2, 0x36fab4, 'HwHeadsUpTouchHelperImpl.handleHeadsUpFling',
         '->isPinned(', '->isCollapseGesture()', '->removeAutoRemovalCallbacks(', '->onSnoozingChanged('),
        (2, 0x440d2c, 'ViewState.startYTranslationAnimation',
         '->mUsePhysicsForMovement:', '->getCustomInterpolator(', '->setInterpolator(', '->setDuration('),
        (2, 0x43ed3c, 'StackStateAnimator$1.getCustomInterpolator',
         '->mHeadsUpAppearChildren:', '->TRANSLATION_Y:', '->getHeadsUpInterpolator(', '->mHeadsUpDisappearChildren:'),
        (2, 0x37acd4, 'HwStackScrollAlgorithmImpl.getHeadsUpInterpolator',
         '(80)', '(14)', 'SpringInterpolator;-><init>(FF)'),
        (1, 0x7bd3c0, 'SpringInterpolator.<init>', 'SpringModelBase;-><init>(FFF)', '->setEndPosition('),
        (2, 0x4b47cc, 'NotificationPanelView.flingSettings', 'haptic.systemui.notifications_expand',
         '->checkOutHwVibrator(')],
}


def check(condition, detail):
    if not condition:
        raise ValueError(detail)


def resolve(mirror):
    files, metadata = {}, {}
    with (ROOT / 'snapshot/inventory.tsv').open(encoding='utf-8', newline='') as f:
        for row in csv.DictReader(f, delimiter='\t'):
            if row['source'] != 'honor':
                continue
            name = Path(row['path']).name
            if name == 'HapticsPolicy.xml' and row['path'].startswith('odm/'):
                name = 'odm-' + name
            check(name not in files, f'duplicate {name}')
            files[name] = mirror / name if mirror else ROOT / row['workspace_path']
            metadata[name] = row
    return files, metadata


def trace(apk, path):
    want = DEX.get(apk, [])
    need = {key[:3] for key in want}
    check(len(need) == len(want), f'{apk} duplicate method specification')
    matched = set()
    entries = []
    for entry, dex in dexes(path):
        index = int(entry[7:-4] or '1')
        active = {(code, member): refs for i, code, member, *refs in want if index == i}
        owners = {name.split('.', 1)[0] for off, name in active}
        framework = apk == 'framework.jar' and index == 5
        if not owners and not framework:
            continue
        for at, cls, parent, flags, body in dex.definitions():
            short = cls.rsplit('/', 1)[-1][:-1]
            if framework and cls == 'Lcom/android/internal/statusbar/StatusBarIcon;':
                icon = next((sig for kind, sig, access, _ in dex.members(body)
                             if kind == 'field' and access & 1 and sig.endswith('->icon:Landroid/graphics/drawable/Icon;')), None)
                check(icon and at == 0x1b7d94, 'status icon carrier')
                entries.append(dict(dex=entry, class_def=hex(at), field=icon))
            if short not in owners:
                continue
            for kind, sig, access, off in dex.members(body):
                if kind != 'method' or not off:
                    continue
                key = short + '.' + sig.split(';->', 1)[-1].split('(', 1)[0]
                sequence = active.get((off, key))
                if not sequence:
                    continue
                generator = lines(dex, off)
                hits = []
                for ref in sequence:
                    hit = next(((pc, v) for pc, v in generator if ref in v), None)
                    check(hit, f'{apk} {key} {hex(off)} missing {ref}')
                    hits.append(dict(pc=hex(hit[0]), instruction=hit[1]))
                entries.append(dict(dex=entry, class_def=hex(at), code_item=hex(off), method=sig, refs=hits))
                matched.add((index, off, key))
    check(matched == need and entries, f'{apk} missing {need - matched}')
    return entries

LAYOUTS = {
    'hn_status_bar_contents': ['HwStatusbarContents','HwSystemIconParentView','HwSystemIconsMore','HnNetWorkIconsMore'],
    'hw_status_bar_clock': ['HwStatusBarClock'],
    'keyguard_status_bar': ['HwStatusbarContents'],
    'hw_notch_qs_header_status_bar': ['HwStatusbarContents'],
    'notification_icon_area': ['HwNotificationIconContainer'],
    'hw_signal_cluster_view_notch': ['HwOperatorIconParentView'],
    'signal_unit_normal_view': ['SignalUnitNormalView'],
    'signal_unit_normal_view_four': ['SignalUnitNormalView'],
    'signal_unit_telecom_view': ['SignalUnitTelecomView'],
    'signal_unit_uct_view': ['SignalUnitUCTView'],
    'status_bar_pipeline_wifi': ['HnModernStatusBarWifiView','AlphaOptimizedImageView','TintImageView'],
    'hn_stacked_mobile_icon': ['TintImageView'],
    'control_center_container': ['HnControlCenterContainer'],
    'control_center_compose_container': ['HnControlCenterContainer'],
    'control_center_media_view': ['HnControlCenterMediaView'],
    'plugin_frame_header': ['HnControlCenterHeader'],
    'control_center_brightness': ['HnBrightnessSliderView'],
    'control_center_volume': ['QsVolumeContainer'],
    'central_slider_view': ['HnCentralToggleSlider','LottieAnimationView'],
    'hn_central_slider_view_impl': ['HnCentralToggleSlider','LottieAnimationView'],
    'status_bar_expanded': ['NotificationStackScrollLayout'],
    'status_bar_notification_row': ['HnExpandableNotificationRow', 'HnSwipeLayoutRow',
                                    'NotificationBackgroundView', 'NotificationContentView'],
    'notification_children_container': ['HnNotificationChildrenContainer'],
    'dynamic_card': ['DynamicCardView', 'DynamicCardContainerLayout'],
    'hndynamiccapsule_l_image_r_text': ['HnDynamicCapsuleLayout', 'HnCapsuleTextView'],
    'hnstatuscapsule_start_image_end_text': ['HnStatusCapsuleTextView', 'HnStatusCapsuleChronometer'],
}

# Framework-inflated notification views and their SystemUI wrapper fields.
TEMPLATE = {
    'id/status_bar_latest_event_content': '0x010205fa',
    'id/title': '0x01020016', 'id/hn_content_title': '0x010203c7', 'id/text': '0x0102061c',
    'id/right_icon': '0x0102057a', 'id/big_text': '0x01020295',
    'id/big_picture': '0x01020294', 'id/progress': '0x0102000d', 'id/media_actions': '0x01020462',
    'id/app_name_text': '0x01020266', 'id/time': '0x0102063d', 'id/chronometer': '0x010202cf',
    'id/chronometer_call_ongoing': '0x010202d0', 'id/conversation_text': '0x01020311',
    'id/notification_messaging': '0x010204da', 'id/group_message_container': '0x010203ad',
    'id/message_name': '0x0102046f', 'id/message_text': '0x01020470', 'id/notification_header': '0x010204c7',
    'id/header_text': '0x010203b8', 'id/header_text_secondary': '0x010203ba',
    'id/column_small_icons': '0x010202e5', 'id/notification_expand_and_time': '0x010204c6',
    'dimen/magic_text_size_body3': '0x0105029a', 'dimen/notification_column_icons_icon_size': '0x01050317',
    'string/magic_text_font_family_medium': '0x01040732', 'string/magic_text_font_family_regular': '0x01040733',
    'dimen/magic_text_size_caption1': '0x0105029d', 'dimen/notification_right_icon_size': '0x0105039d'
}
TEMPLATE_LAYOUT = {
    'notification_template_material_big_call': ['HnCallLayout', '@0x010205fa', '@0x01020016', '@0x0102061c'],
    'notification_template_material_big_call_ongoing': ['HnCallLayout', '@0x010205fa', 'Chronometer', '@0x010202d0'],
    'notification_template_material_big_media': ['MediaNotificationView', '@0x010205fa', '@0x01020462'],
    'hn_notification_template_material_three_action_media': ['MediaNotificationView', '@0x01020462'],
    'notification_template_material_big_messaging': ['MessagingLayout', '@0x010205fa', '@0x010204da'],
    'notification_template_material_big_conversation': ['HnConversationLayout', '@0x010205fa', '@0x010204da'],
    'notification_template_material_big_picture': ['BigPictureNotificationImageView', '@0x01020294'],
    'notification_template_conversation_header': ['@0x01020311', '@0x01020266', '@0x0102063d'],
    'notification_template_messaging_group': ['MessagingGroup', '@0x010205fa', '@0x0102046f', '@0x010203ad'],
    'notification_template_messaging_text_message': ['MessagingTextMessage', '@0x01020470', '@0x0105029d'],
    'notification_template_material_compact_heads_up_base': ['FrameLayout', '@0x010205fa', '@0x01020016'],
    'notification_template_material_messaging_compact_heads_up': ['CompactMessagingLayout', '@0x010205fa', '@0x01020016'],
    'hn_notification_template_group_header': ['NotificationHeaderView', '@0x010204c7'],
    'hn_notification_template_notification_progress_bar': ['HnNotificationProgressBar', '@0x0102000d'],
    'hn_notification_template_column_small_icons': ['@0x010202e5', 'CachingIconView', '@0x01050317'],
    'hn_notification_template_expand_and_time': ['@0x010204c6', 'DateTimeView', '@0x0102063d', '@0x0105029a'],
    'hn_notification_template_material_progress_style': ['FrameLayout', '@0x010205fa'],
    'hn_notification_template_material_base': ['FrameLayout', '@0x010205fa'],
    'hn_notification_template_material_base_progress_style': ['FrameLayout', '@0x010205fa'],
    'notification_template_material_big_text': ['@0x010205fa', 'ImageFloatingTextView', '@0x0105029d', '@0x01020295'],
    'notification_template_part_line1': ['TextView', '@0x0105029d', '@0x01020016', '@0x01040732'],
    'notification_template_text': ['ImageFloatingTextView', '@0x0105029d', '@0x0102061c', '@0x01040733'],
    'notification_template_right_icon': ['CachingIconView', '@0x0102057a', '@0x0105039d',
                                         'scaleType(0x0101011d)=6', 'clipToOutline(0x01010628)=true'],
}
MANIFEST = {
    'DeviceControlCenter.apk': ['com.hihonor.controlviewnew.plugin.SuperDevicePluginImpl',
                                'com.hihonor.controlcenter.action.CONTROL_CENTER',
                                'com.hihonor.controlcenter.superdevice.service.ControlCenterFrameworkService',
                                'com.hihonor.controlcenter.settings.SuperDeviceSettingsActivity',
                                'com.android.systemui.permission.PLUGIN'],
    'HnAOD.apk': ['com.hihonor.aod.doze.DozeService', 'com.hihonor.aod.AODService',
                  'android.permission.BIND_DREAM_SERVICE'],
    HOST: ['com.android.systemui.statusbar.phone.DesktopDropDownGestureService',
           'com.hihonor.action.ACTION_DESKTOP_DROP_DOWN', 'com.android.systemui.doze.AODService'],
}
OVERLAYS = {
    'SystemUIResOverlay.apk': ('com.android.systemui', 5, True),
    'frameworkResOverlay.apk': ('android', 5, True),
    'frameworkResHnextOverlay.apk': ('androidhnext', 5, True),
    'NavBarHideOverlay.apk': ('android', 1, False),
}
BAR = ['dimen/status_bar_padding' + suffix for suffix in ['', '_bottom', '_top', '_notch']]
PANEL = ['dimen/status_bar_height_default', 'dimen/status_bar_height_portrait',
         'string/config_dozeComponent', 'string/config_mainBuiltInDisplayCutout']
NAV = ['dimen/navigation_bar_height', 'dimen/navigation_bar_height_landscape', 'dimen/navigation_bar_frame_height']
MATERIAL = ['bool/hn_config_enable_notification_classify', 'bool/hn_transparent_material_flowLight',
            'bool/hn_transparent_material_hdr', 'bool/hn_transparent_material_outlineShadow',
            'integer/hn_transparent_material_level', 'xml/anim_systemui_feature']
TRANSPORT = {
    'prev': ('0x7f082021', 'play_last', '0x0203160d'),
    'next': ('0x7f082016', 'play_next', '0x0203160e'),
    'pause': ('0x7f082017', 'pause', '0x02030853'),
    'play': ('0x7f08201c', 'play', '0x02030867'),
}
RES = {
    HOST: [*BAR, 'id/notif_top_blur_view', 'id/control_top_blur_view',
           'dimen/notification_corner_radius', 'dimen/notification_corner_radius_music',
           'color/media_btn_color_control_center', *('drawable/ic_media_'+key for key in TRANSPORT)],
    'framework-res.apk': [*PANEL, *NAV, *TEMPLATE, 'dimen/status_bar_icon_size', 'bool/config_showNavigationBar'],
    'framework-res-hnext.apk': [*MATERIAL, 'color/magic_primary', 'color/magic_primary_color_5',
                               'dimen/notification_corner_radius_card', 'dimen/notification_corner_radius_music',
                               'dimen/magic_text_size_body1',
                               *(f'drawable/icsvg_public_{ref}_filled' for _, ref, _ in TRANSPORT.values())],
    'frameworkResOverlay.apk': PANEL,
    'frameworkResHnextOverlay.apk': MATERIAL,
    'SystemUIResOverlay.apk': BAR,
    'NavBarHideOverlay.apk': NAV,
}
CONFIG = {'hn_display_layout_configuration.xml', 'fonts.xml', 'font_fallback.xml',
          'com.android.systemui.xml', 'HapticsPolicy.xml', 'odm-HapticsPolicy.xml', 'Hapticsconfig.xml',
          'notification_capsulelist.xml', 'notification_control.json', 'SystemUI-application-compat-config.xml'}


def dump(aapt2, path, name=None):
    args = [aapt2, 'dump', 'resources', path] if name is None else [aapt2, 'dump', 'xmltree', path, '--file', name]
    return sdk_run(*args, stdout=subprocess.PIPE).stdout.decode('utf-8', 'replace').replace('\r', '')


def resources(aapt2, path, names):
    table = {}
    current = None
    for line in dump(aapt2, path).splitlines():
        head = re.match(r'^    resource (0x[\da-f]+) (\S+)', line)
        if head:
            current = head[2] if head[2] in names else None
            if current:
                table[current] = {'id': head[1], 'values': {}}
        elif current:
            v = re.match(r'^\s+\(([^)]*)\) (.+)', line)
            if v and v[1] in ('', 'land', 'port', 'night', '420dpi', '491dpi', '560dpi'):
                table[current]['values'][v[1] or 'default'] = v[2].strip()
    check(set(names) == set(table), f'{path.name}: missing {set(names)-set(table)}')
    return table


def inspect_apk(aapt2, name, path, row):
    if name in RES:
        row['resources'] = resources(aapt2, path, RES[name])
    if name in MANIFEST or name in OVERLAYS:
        tree = dump(aapt2, path, 'AndroidManifest.xml')
        if name in MANIFEST:
            names = set(re.findall(r'android:(?:name|permission)(?:\(0x[0-9a-f]+\))?="([^"]+)"', tree))
            check(set(MANIFEST[name]).issubset(names), f'{name} manifest {set(MANIFEST[name])-names}')
            row['manifest'] = MANIFEST[name]
        if name in OVERLAYS:
            target, priority, static = OVERLAYS[name]
            attrs = dict(re.findall(r'android:(\w+)(?:\(0x[0-9a-f]+\))?=("[^"]*"|\S+)', tree))
            check(attrs['targetPackage'] == f'"{target}"' and int(attrs['priority'], 0) == priority
                  and (attrs.get('isStatic') == 'true') == static, f'{name} overlay manifest')
            row['overlay'] = dict(target=target, priority=priority, static=static)
    if name == 'framework-res.apk':
        row['layout'] = {}
        for key, item in TEMPLATE.items():
            check(row['resources'][key]['id'] == item, key)
        for layout, expected in TEMPLATE_LAYOUT.items():
            xml = dump(aapt2, path, f'res/layout/{layout}.xml')
            for item in expected:
                check(item in xml, layout + ' missing ' + item)
            row['layout'][layout] = expected
    if name == HOST:
        row['layout'] = {}
        for layout, expected in LAYOUTS.items():
            xml = dump(aapt2, path, f'res/layout/{layout}.xml')
            items = [s for s in re.findall(r'E: ([\w.$]+)', xml) if s.rsplit('.', 1)[-1] in expected]
            check(set(expected) == {i.rsplit('.', 1)[-1] for i in items}, f'{layout}: {items}')
            row['layout'][layout] = items
        row['media'] = {}
        check(row['resources']['color/media_btn_color_control_center']['id'] == '0x7f060d9d', 'media foreground')
        check(row['resources']['id/notif_top_blur_view']['id'] == '0x7f0a0b03', 'notice blur exclusion')
        check(row['resources']['id/control_top_blur_view']['id'] == '0x7f0a037f', 'control blur exclusion')
        for key, (item, ref, icon) in TRANSPORT.items():
            layout = 'drawable/ic_media_' + key
            xml = dump(aapt2, path, f'res/{layout}.xml')
            check(row['resources'][layout]['id'] == item and 'class="com.hihonor.android.widget.HnIconVectorDrawable"' in xml
                  and f':iconSrc(0x0201011e)=@{icon}' in xml, layout)
            row['media'][key] = dict(vector=icon, resource=f'drawable/icsvg_public_{ref}_filled')
    if name == 'frameworkResHnextOverlay.apk':
        xml = dump(aapt2, path, 'res/xml/anim_systemui_feature.xml')
        row['motion'] = {}
        key = ''
        for line in xml.splitlines():
            element = re.search(r'E: (\w+)', line)
            if element:
                key = element[1]
            attr = re.search(r'A: (name|val)=("[^"]*"|\S+)', line)
            if not attr:
                continue
            value = attr[2].strip('"')
            if key == 'level':
                level = value
            elif key == 'target':
                target = value
            elif key == 'animator':
                animation = value
            elif attr[1] == 'name':
                parameter = value
            else:
                row['motion'][f'{level}/{target}/{animation}/{parameter}'] = value
        check(row['motion']['0/notification_shade_bg/blur/level'] == '2', 'shade blur level')


def inspect_config(name, path):
    if name.endswith('.json'):
        return sorted(json.loads(path.read_text(encoding='utf-8-sig')))
    root = ET.parse(path).getroot()
    if name == 'com.android.systemui.xml':
        acl = root.find("privapp-permissions[@package='com.android.systemui']")
        values = {p.get('name') for p in acl.findall('permission')}
        expected = ['android.permission.'+key for key in ('CONTROL_KEYGUARD_SECURE_NOTIFICATIONS',
                    'MEDIA_CONTENT_CONTROL', 'STATUS_BAR', 'INTERACT_ACROSS_USERS')]
        check(set(expected).issubset(values), 'system permission file')
        return dict(count=len(values), relevant=expected)
    if name == 'hn_display_layout_configuration.xml':
        values = [(int(layout.findtext('state')), int(d.findtext('address')),
                   d.get('enabled'), d.get('defaultDisplay'), d.get('isDefault'))
                  for layout in root.findall('layout') for d in layout.findall('display')]
        check(len(values) == 9 and all(x[2]=='true' and 'true' in x[3:] for x in values), 'layout XML')
        return [dict(state=s, address=a, enabled=e, defaultDisplay=d, isDefault=i) for s,a,e,d,i in values]
    if name.startswith('display_id_'):
        check(root.tag == 'displayConfiguration', name)
        points = root.findall('screenBrightnessMap/point')
        return dict(tags=[item.tag for item in root], light=root.findtext('lightSensor/type'),
                    points=len(points), nits=[p.findtext('nits') for p in points[::max(1, len(points)-1)]])
    if name in ('fonts.xml', 'font_fallback.xml'):
        return [dict(weight=p.get('weight'), font=p.text.strip() if p.text else '', style=p.get('style'))
                for p in root.findall("family[@name='sans-serif']/font")]
    return dict(root=root.tag, sections=[(node.tag, len(node)) for node in root])


def compare(table):
    for entry in table[HOST]['media'].values():
        check(entry['vector'] == table['framework-res-hnext.apk']['resources'][entry['resource']]['id'],
              entry['resource'])
    def get(apk, key, config='default'):
        return table[apk]['resources'][key]['values'][config]
    for source, target, name in [('notification_corner_radius', 'notification_corner_radius_card', 'card'),
                                 ('notification_corner_radius_music', 'notification_corner_radius_music', 'media')]:
        check(get(HOST, 'dimen/'+source) == '@'+table['framework-res-hnext.apk']['resources']['dimen/'+target]['id'],
              name+' cross-package resource')
    check(get('frameworkResOverlay.apk', PANEL[1], '560dpi') == '141.000000px' and
          get('frameworkResOverlay.apk', PANEL[3], '560dpi') == '"M-141,0h282v141h-282"', 'target cutout')
    check(get('frameworkResOverlay.apk', PANEL[2]) == '"com.hihonor.aod/.doze.DozeService"', 'doze selector')
    check(get('SystemUIResOverlay.apk', BAR[3], '560dpi') == '16.000000dp', 'notch spacing')
    check(get('framework-res.apk', 'dimen/magic_text_size_body3') == '12.000000sp', 'stock header time')
    check(get('framework-res.apk', 'dimen/notification_column_icons_icon_size') == '32.000000dp', 'stock group icon')
    check(get('framework-res.apk', 'dimen/magic_text_size_caption1') == '13.000000sp', 'stock text size')
    check(get('framework-res.apk', 'dimen/notification_right_icon_size') == '40.000000dp', 'stock thumbnail')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--mirror', type=Path, help='Optional flat local mirror. The original SHA-256 is mandatory.')
    args = parser.parse_args()
    _, bt, _ = sdk_tools()
    aapt2 = exe(bt, 'aapt2')
    files, metadata = resolve(args.mirror)
    wanted = set(DEX) | set(RES) | set(MANIFEST) | CONFIG | {'framework.jar'}
    screens = {name for name in files if re.fullmatch('display_id_[0-9]+[.]xml', name)}
    check(len(screens) == 8, 'display_id inventory')
    table = {}
    for name in sorted(wanted | screens):
        path = files[name]
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        check(digest == metadata[name]['sha256'], f'{name} wrong snapshot')
        row = table[name] = dict(file=metadata[name]['workspace_path'], sha256=digest)
        if name in DEX or name == 'framework.jar':
            row['dex'] = trace(name, path)
        if name.endswith('.apk'):
            inspect_apk(aapt2, name, path, row)
        if name in CONFIG or name in screens:
            row['config'] = inspect_config(name, path)
    compare(table)
    OUT.mkdir(parents=True, exist_ok=True)
    counts = Counter(files=len(table), xml_layouts=sum(len(t.get('layout', {})) for t in table.values()), resource_entries=sum(
        len(r.get('resources', [])) for r in table.values()))
    for row in table.values():
        for method in row.get('dex', []):
            counts['definitions'] += 1
            counts['instruction_refs'] += len(method.get('refs', []))
    (OUT/'companions.json').write_text(json.dumps(
        dict(level='static archive, branch references only', counts=counts, archives=table),
        ensure_ascii=False, indent=2)+'\n', encoding='utf-8', newline='\n')
    print('Verified', dict(counts))


if __name__ == '__main__':
    main()
