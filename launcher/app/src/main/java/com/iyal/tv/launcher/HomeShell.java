package com.iyal.tv.launcher;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Thin coordinator wiring the modular TV Home components:
 *  - {@link HomeTheme}          tokens, easing curves, custom drawables
 *  - {@link HomeSpring}         single critically-damped float spring
 *  - {@link HomeHeroView}       cinema backdrop, clock/date, title slide, dots
 *  - {@link HomeNavBar}         floating dock pill, spotlight, pinned apps
 *  - {@link HomeAppsOverlay}    single shared peek strip / expanded Apps view / Your Apps & Games
 *  - {@link HomeProfilePane}    inline profile switcher & champagne focus plate
 *  - {@link HomeSettingsPane}   5x2 settings card grid
 *  - {@link HomeInputsPane}     inline Inputs pane matching Apps hero, spotlight & per-type details
 *  - {@link HomeOptionsDrawer}  right-edge options menu
 */
final class HomeShell {
    static final int SUB_AUDIO = 1;
    static final int SUB_REMAP = 2;
    static final int SUB_PROFILES = 3;
    static final int SUB_LANGUAGE = 4;
    static final int SUB_UPDATE = 5;
    static final int SUB_ABOUT = 6;

    interface Actions {
        void onSwitchProfile(Profiles.Profile profile);
        void onAddAccount();
        void onManageAccounts();
        void onNetwork();
        boolean hasInputs();
        void onInputs();
        java.util.List<HomeInputsPane.InputEntry> listInputs();
        void onAppsLibrary();
        void onGetMoreApps();
        void onLauncherSettings();
        void onSettingsSubpage(int page);
        void onSystemAction(String settingsAction);
        void onSaveOrder();
        void onAppInfo(String pkg);
        void onUninstallApp(String pkg);
    }

    private enum Mode { HOME, PROFILE, SETTINGS, INPUTS, APPS }
    private enum GridReturn { STRIP, MORE_BTN, HOME_DOCK }

    private final Activity activity;
    private final AppAdapter adapter;
    private final Actions actions;
    private final HomeTheme theme;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final FrameLayout root;

    private final HomeHeroView hero;
    private final HomeNavBar navBar;
    private final HomeAppsOverlay appsOverlay;
    private final HomeProfilePane profilePane;
    private final HomeSettingsPane settingsPane;
    private final HomeInputsPane inputsPane;
    private final HomeOptionsDrawer optionsDrawer;
    private final HomeSpring spring;

    private boolean isTamil;
    private Mode mode = Mode.HOME;
    private Runnable pendingTabSwap;
    private View lastDockFocus;
    private int focusedAppIndex = 0;
    private boolean appsFromHome = false;
    private GridReturn gridReturn = GridReturn.STRIP;
    private boolean appsDirty = true;
    private boolean movingMode = false;
    private String movingKey = null;
    private long lastNavSoundMs = 0L;

    HomeShell(Activity activity, AppAdapter adapter, Actions actions) {
        this.activity = activity;
        this.adapter = adapter;
        this.actions = actions;
        this.theme = new HomeTheme(activity);
        this.isTamil = isTamilLocale();

        this.root = new FrameLayout(activity);
        this.root.setBackgroundColor(HomeTheme.BG_BASE);
        this.root.setClipChildren(false);
        this.root.setSoundEffectsEnabled(true);

        int dockRestY = theme.dp(HomeTheme.DOCK_REST_Y_DP);

        // 1. Hero backdrop, clock/date, title, dots
        hero = new HomeHeroView(activity, theme);
        root.addView(hero.view(), HomeTheme.matchParent());

        // 2. Inline profile switcher pane
        profilePane = new HomeProfilePane(activity, theme, new HomeProfilePane.Callbacks() {
            @Override public void onProfileSelected(Profiles.Profile profile) {
                actions.onSwitchProfile(profile);
                refreshProfile();
                setMode(Mode.HOME, true);
                navBar.homeBtn().requestFocus();
            }
            @Override public void onAddAccount() { actions.onAddAccount(); }
            @Override public void onManageAccounts() { actions.onManageAccounts(); }
            @Override public void onItemFocused() {
                if (mode == Mode.PROFILE) {
                    spring.animateTo(1f);
                    navBar.fadeSpotlightOut();
                }
            }
        });
        FrameLayout.LayoutParams ppLp = HomeTheme.matchParent();
        root.addView(profilePane.view(), ppLp);

        // 4. Settings 5x2 grid pane
        settingsPane = new HomeSettingsPane(activity, theme, new HomeSettingsPane.Callbacks() {
            @Override public void onSystemAction(String settingsAction) { actions.onSystemAction(settingsAction); }
            @Override public void onSettingsSubpage(int page) { actions.onSettingsSubpage(page); }
            @Override public void onAllSettings() { actions.onLauncherSettings(); }
            @Override public void onTileFocused() {
                if (mode == Mode.SETTINGS) {
                    spring.animateTo(1f);
                    if (settingsPane.view().getScrollY() != 0) settingsPane.view().scrollTo(0, 0);
                    navBar.fadeSpotlightOut();
                }
            }
        });
        FrameLayout.LayoutParams ssLp = HomeTheme.matchParent();
        ssLp.topMargin = theme.dp(HomeTheme.NAV_PILL_BOTTOM_DP);
        root.addView(settingsPane.view(), ssLp);

        // 4b. Inline 5-column HDMI/Inputs grid pane matching Apps hero, spotlight & per-type details
        inputsPane = new HomeInputsPane(activity, theme, new HomeInputsPane.Callbacks() {
            @Override public java.util.List<HomeInputsPane.InputEntry> listInputs() {
                return actions.listInputs();
            }
            @Override public void onTileFocused() {
                if (mode == Mode.INPUTS) {
                    spring.animateTo(1f);
                    navBar.fadeSpotlightOut();
                }
            }
        });
        root.addView(inputsPane.view(), HomeTheme.matchParent());

        // 5. Unified Apps strip & overlay (single shared layer: peeks beneath dock on Home,
        //    glides smoothly upward 64dp on Down/More Apps with ZERO swap or morph!)
        appsOverlay = new HomeAppsOverlay(activity, theme, isTamil, new HomeAppsOverlay.Callbacks() {
            @Override public void onAppFocused(int appIndex) {
                focusedAppIndex = appIndex;
                if (mode == Mode.HOME) showHeroApp(appIndex, true);
            }
            @Override public void onAppClicked(int appIndex) { adapter.launchAt(appIndex); }
            @Override public void onAppLongClick(int appIndex) { openOptions(appIndex); }
            @Override public void onGetMoreApps() { actions.onGetMoreApps(); }
            @Override public void onFullGridChanged(boolean open) {
                navBar.view().setDescendantFocusability(open
                        ? ViewGroup.FOCUS_BLOCK_DESCENDANTS
                        : ViewGroup.FOCUS_AFTER_DESCENDANTS);
                navBar.view().setVisibility(open ? View.GONE : View.VISIBLE);
                if (open) {
                    navBar.applyActionsScroll(0f);
                    navBar.fadeSpotlightOut();
                }
            }
            @Override public void onActionScroll(float progress) {
                if (mode == Mode.APPS) {
                    navBar.applyActionsScroll(progress);
                } else {
                    navBar.applyActionsScroll(0f);
                }
            }
            @Override public void onNavFocusSound() {
                playNavSound(KeyEvent.KEYCODE_DPAD_RIGHT);
            }
        });
        root.addView(appsOverlay.view(), HomeTheme.matchParent());

        // 6. Floating minimal dock bar
        navBar = new HomeNavBar(activity, theme, isTamil, new HomeNavBar.Callbacks() {
            @Override public boolean hasInputs() { return actions.hasInputs(); }
            @Override public void onNetwork() { actions.onNetwork(); }
            @Override public void onInputs() { actions.onInputs(); }
            @Override public void onTabFocused(String kind, String title, int color, int dotIndex, View btn) {
                lastDockFocus = btn;
                if ("more".equals(kind) && mode == Mode.APPS && !appsFromHome) {
                    navBar.setMoreAppsSelected(true);
                    return;
                }
                showHeroSection(title, color, dotIndex, true);
                if ("profile".equals(kind)) {
                    scheduleMode(Mode.PROFILE);
                } else if ("settings".equals(kind)) {
                    scheduleMode(Mode.SETTINGS);
                } else if ("inputs".equals(kind) && actions.hasInputs()) {
                    scheduleMode(Mode.INPUTS);
                } else {
                    if (mode != Mode.HOME) scheduleMode(Mode.HOME);
                }
                if (spring.target() > 0.5f) spring.animateTo(0f);
            }
            @Override public void onProfileClicked() {
                setMode(Mode.PROFILE, true);
                root.post(() -> {
                    View av = profilePane.firstAvatar();
                    if (av != null) av.requestFocus();
                });
            }
            @Override public void onHomeClicked() {
                setMode(Mode.HOME, true);
                spring.animateTo(0f);
            }
            @Override public void onInputsClicked() {
                if (actions.hasInputs()) {
                    inputsPane.rebuild(navBar.inputsBtn(), isTamil);
                    if (inputsPane.firstTile() != null) {
                        setMode(Mode.INPUTS, true);
                        root.post(() -> {
                            View t = inputsPane.firstTile();
                            if (t != null) t.requestFocus();
                        });
                        return;
                    }
                }
                actions.onInputs();
            }
            @Override public void onMoreAppsClicked() {
                appsFromHome = false;
                gridReturn = GridReturn.MORE_BTN;
                openFullGridDirect(0, null);
            }
            @Override public void onSettingsClicked() {
                setMode(Mode.SETTINGS, true);
                root.post(() -> {
                    View t = settingsPane.firstTile();
                    if (t != null) t.requestFocus();
                });
            }
            @Override public void onPinnedFocused(int appIndex, View tile) {
                lastDockFocus = tile;
                appsOverlay.fadeSpotlightOut();
                if (mode != Mode.HOME) scheduleMode(Mode.HOME);
                if (spring.target() > 0.5f) spring.animateTo(0f);
                focusedAppIndex = appIndex;
                showHeroApp(appIndex, true);
            }
            @Override public void onPinnedClicked(int appIndex) { adapter.launchAt(appIndex); }
            @Override public void onPinnedLongClick(int appIndex) { openOptions(appIndex); }
        });
        FrameLayout.LayoutParams dwLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, theme.dp(HomeTheme.DOCK_HEIGHT_DP + 46));
        dwLp.topMargin = dockRestY - theme.dp(11);
        root.addView(navBar.view(), dwLp);

        settingsPane.rebuild(isTamil, navBar.settingsBtn());
        if (actions.hasInputs()) inputsPane.rebuild(navBar.inputsBtn(), isTamil);
        navBar.wireFocusGraph(profilePane.firstAvatar(), settingsPane.firstTile(),
                inputsPane.firstTile(), appsOverlay.firstStripTile());
        root.post(() -> navBar.slideSpotlightTo(navBar.homeBtn(), 1f, false));

        profilePane.setActive(false);
        settingsPane.setActive(false);
        inputsPane.setActive(false);
        appsOverlay.setActive(false);

        // 7. Right-edge OPTIONS drawer
        optionsDrawer = new HomeOptionsDrawer(activity, theme, isTamil, new HomeOptionsDrawer.Callbacks() {
            @Override public void onOpen(int appIndex) { adapter.launchAt(appIndex); }
            @Override public void onMove(int appIndex) { startMove(appIndex); }
            @Override public void onMoveToFront(int appIndex) {
                if (appIndex > 0) {
                    adapter.move(appIndex, 0);
                    actions.onSaveOrder();
                    refreshApps();
                    View v = appsOverlay.isShowingFullGrid()
                            ? appsOverlay.tileAt(0)
                            : appsOverlay.firstStripTile();
                    if (v != null) v.requestFocus();
                }
            }
            @Override public void onMoreInfo(String pkg) { actions.onAppInfo(pkg); }
            @Override public void onUninstall(String pkg) { actions.onUninstallApp(pkg); }
            @Override public void onRestoreFocus(int appIndex) {
                View restore = mode == Mode.APPS ? appsOverlay.tileAt(appIndex) : tileOnHome(appIndex);
                if (restore != null) restore.requestFocus();
            }
        });
        root.addView(optionsDrawer.view(), HomeTheme.matchParent());

        // 8. Synchronized spring driver
        spring = new HomeSpring(new HomeSpring.Listener() {
            @Override public void onUpdate(float progress) { applyFloatProgress(progress); }
            @Override public void onSettled(float target) {
                if (target < 0.1f) {
                    hero.flushPending(adapter);
                    if (mode != Mode.HOME && mode != Mode.APPS) {
                        appsOverlay.view().setVisibility(View.GONE);
                    }
                } else if (target > 0.9f && (mode == Mode.APPS || mode == Mode.INPUTS)) {
                    hero.view().setVisibility(View.GONE);
                }
            }
        });
        applyFloatProgress(0f);
    }

    View view() {
        return root;
    }

    void clearCache() {}

    void focusDefault() {
        setMode(Mode.HOME, false);
        navBar.homeBtn().requestFocus();
    }

    boolean handleKey(KeyEvent event) {
        int code = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean up = event.getAction() == KeyEvent.ACTION_UP && !event.isCanceled();

        if (code == KeyEvent.KEYCODE_MENU) {
            if (up && !optionsDrawer.isOpen() && !movingMode
                    && focusedAppIndex >= 0 && focusedAppIndex < adapter.appCount()) {
                if (mode == Mode.HOME || mode == Mode.APPS) {
                    openOptions(focusedAppIndex);
                }
            }
            return true;
        }

        if (movingMode) {
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                if (up) finishMove(true);
                return true;
            }
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                if (up) finishMove(false);
                return true;
            }
            if (down) {
                switch (code) {
                    case KeyEvent.KEYCODE_DPAD_LEFT:  stepMove(-1, code); return true;
                    case KeyEvent.KEYCODE_DPAD_RIGHT: stepMove(+1, code); return true;
                    case KeyEvent.KEYCODE_DPAD_UP:    stepMove(-(mode == Mode.APPS ? HomeTheme.PINNED_COUNT : HomeTheme.GRID_COLS), code); return true;
                    case KeyEvent.KEYCODE_DPAD_DOWN:  stepMove(+(mode == Mode.APPS ? HomeTheme.PINNED_COUNT : HomeTheme.GRID_COLS), code); return true;
                }
            }
            return true;
        }

        if (optionsDrawer.isOpen()) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                if (up) optionsDrawer.close();
                return true;
            }
            if (optionsDrawer.handleDpadKey(code, down)) {
                return true;
            }
        }

        if (code == KeyEvent.KEYCODE_BACK) {
            if (up) handleBack();
            return true;
        }

        if (!optionsDrawer.isOpen() && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN
                || code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            View curCheck = activity.getCurrentFocus();
            if (curCheck == null || curCheck == settingsPane.view() || curCheck == inputsPane.scrollView()) {
                if (down) {
                    View target = (lastDockFocus != null && lastDockFocus.isAttachedToWindow())
                            ? lastDockFocus : navBar.homeBtn();
                    target.requestFocus();
                }
                return true;
            }
        }

        if (!optionsDrawer.isOpen() && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
            View cur = activity.getCurrentFocus();
            if (cur != null) {
                if (code == KeyEvent.KEYCODE_DPAD_DOWN && navBar.isDockView(cur)) {
                    if (down) {
                        lastDockFocus = cur;
                        if (cur == navBar.profileBtn() && profilePane.firstAvatar() != null) {
                            if (mode != Mode.PROFILE) setMode(Mode.PROFILE, true);
                            playNavSound(code);
                            profilePane.firstAvatar().requestFocus();
                        } else if (cur == navBar.settingsBtn() && settingsPane.firstTile() != null) {
                            if (mode != Mode.SETTINGS) setMode(Mode.SETTINGS, true);
                            playNavSound(code);
                            settingsPane.firstTile().requestFocus();
                        } else if (navBar.inputsBtn() != null && cur == navBar.inputsBtn() && inputsPane.firstTile() != null) {
                            if (mode != Mode.INPUTS) setMode(Mode.INPUTS, true);
                            playNavSound(code);
                            inputsPane.firstTile().requestFocus();
                        } else if (cur == navBar.moreAppsBtn()) {
                            appsFromHome = false;
                            gridReturn = GridReturn.STRIP;
                            if (mode != Mode.APPS) {
                                playNavSound(code);
                                setMode(Mode.APPS, true);
                            } else {
                                View restore = appsOverlay.restoreFocusTarget();
                                if (restore != null) {
                                    playNavSound(code);
                                    navBar.fadeSpotlightOut();
                                    restore.requestFocus();
                                }
                            }
                        } else {
                            // Open the exact same HomeAppsOverlay view (same thumbnail, glow, hint, and spacing!)
                            appsFromHome = true;
                            gridReturn = GridReturn.STRIP;
                            playNavSound(code);
                            setMode(Mode.APPS, true);
                        }
                    }
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_UP) {
                    if (navBar.isDockView(cur)) return true;
                    if (mode == Mode.APPS && !appsOverlay.isShowingFullGrid() && appsOverlay.isStripTile(cur)) {
                        if (down) {
                            appsOverlay.saveScroll();
                            appsOverlay.fadeSpotlightOut();
                            View target = appsFromHome
                                    ? ((lastDockFocus != null && lastDockFocus.isAttachedToWindow())
                                        ? lastDockFocus : navBar.homeBtn())
                                    : navBar.moreAppsBtn();
                            playNavSound(code);
                            setMode(Mode.HOME, true);
                            target.requestFocus();
                        }
                        return true;
                    }
                    if (mode == Mode.SETTINGS && settingsPane.isTopRowTile(cur)) {
                        if (down) {
                            playNavSound(code);
                            navBar.settingsBtn().requestFocus();
                        }
                        return true;
                    }
                    if (mode == Mode.INPUTS && inputsPane.isTopRowTile(cur)) {
                        if (down && navBar.inputsBtn() != null) {
                            playNavSound(code);
                            inputsPane.clearSpotlight();
                            navBar.inputsBtn().requestFocus();
                        }
                        return true;
                    }
                    if (mode == Mode.PROFILE && profilePane.isAvatar(cur)) {
                        if (down) {
                            playNavSound(code);
                            navBar.profileBtn().requestFocus();
                        }
                        return true;
                    }
                }
            }
        }

        if (mode == Mode.PROFILE && !optionsDrawer.isOpen()
                && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
            View curProf = activity.getCurrentFocus();
            if (profilePane.isManageBtn(curProf)) return true;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT && curProf == profilePane.firstAvatar()) return true;
        }

        // Distance-based key throttle from Fire TV's GridScrollModifierNode so held/fast arrows
        // stay silky smooth instead of queuing past the visible scroll position.
        if (mode == Mode.APPS && appsOverlay.shouldThrottleKey(event)) {
            return true;
        }
        // Android's ViewRootImpl already plays one native focus sound for unhandled arrow moves
        // (handleKey returning false) when soundEffectsEnabled=true. Only swallowed branches above
        // call playNavSound() directly — avoiding the duplicate echo on top/bottom & card moves.
        return false;
    }

    boolean handleBack() {
        if (movingMode) {
            finishMove(false);
            return true;
        }
        if (optionsDrawer.isOpen()) {
            optionsDrawer.close();
            return true;
        }
        if (mode == Mode.APPS) {
            if (appsOverlay.isShowingFullGrid()) {
                if (gridReturn == GridReturn.MORE_BTN) {
                    gridReturn = GridReturn.STRIP;
                    appsOverlay.closeFullGridHidden();
                    setMode(Mode.HOME, true);
                    navBar.moreAppsBtn().requestFocus();
                } else if (gridReturn == GridReturn.HOME_DOCK) {
                    gridReturn = GridReturn.STRIP;
                    appsOverlay.closeFullGridHidden();
                    setMode(Mode.HOME, true);
                    View target = (lastDockFocus != null && lastDockFocus.isAttachedToWindow())
                            ? lastDockFocus : navBar.homeBtn();
                    target.requestFocus();
                } else {
                    appsOverlay.closeFullGridToStrip();
                }
                return true;
            }
            if (appsOverlay.isInActionsView()) {
                appsOverlay.exitActionsToStrip();
                return true;
            }
            appsOverlay.resetActionScroll();
            setMode(Mode.HOME, true);
            if (appsFromHome && lastDockFocus != null && lastDockFocus.isAttachedToWindow()) {
                lastDockFocus.requestFocus();
            } else {
                navBar.moreAppsBtn().requestFocus();
            }
            return true;
        }
        if (mode == Mode.SETTINGS || mode == Mode.INPUTS) {
            setMode(Mode.HOME, true);
            navBar.homeBtn().requestFocus();
            return true;
        }
        if (mode == Mode.PROFILE) {
            setMode(Mode.HOME, true);
            navBar.profileBtn().requestFocus();
            return true;
        }
        if (spring.target() > 0.5f) {
            spring.animateTo(0f);
            navBar.homeBtn().requestFocus();
            return true;
        }
        return false;
    }

    void syncLocale() {
        isTamil = isTamilLocale();
        navBar.syncLocale(isTamil);
        appsOverlay.syncLocale(isTamil);
        appsOverlay.saveScroll();
        appsOverlay.rebuild(adapter);
        appsDirty = false;
        optionsDrawer.syncLocale(isTamil);
        settingsPane.rebuild(isTamil, navBar.settingsBtn());
        if (actions.hasInputs()) inputsPane.rebuild(navBar.inputsBtn(), isTamil);
        else inputsPane.syncLocale(isTamil);
        navBar.wireFocusGraph(profilePane.firstAvatar(), settingsPane.firstTile(),
                inputsPane.firstTile(), appsOverlay.firstStripTile());
        if (mode == Mode.PROFILE) profilePane.rebuild(navBar.profileBtn(), isTamil);
        if (hero.hasSection()) {
            String title;
            int color;
            if (mode == Mode.SETTINGS) {
                title = isTamil ? "அமைப்புகள்" : "Settings";
                color = 0xFF3A3F4B;
            } else if (mode == Mode.INPUTS) {
                title = isTamil ? "உள்ளீடுகள்" : "Inputs";
                color = 0xFF39414E;
            } else if (mode == Mode.PROFILE) {
                title = isTamil ? "சுயவிவரங்கள்" : "Profiles";
                color = 0xFF47335C;
            } else if (navBar.moreAppsBtn().hasFocus()) {
                title = isTamil ? "மேலும் செயலிகள்" : "More Apps";
                color = 0xFF363D4A;
            } else {
                title = isTamil ? "முகப்பு" : "Home";
                color = 0xFF343B47;
            }
            showHeroSection(title, color, hero.lastDotIndex(), false);
        }
    }

    void refreshProfile() {
        navBar.refreshProfile();
        if (mode == Mode.PROFILE) profilePane.rebuild(navBar.profileBtn(), isTamil);
    }

    void refreshApps() {
        View curFocus = activity.getCurrentFocus();
        int restorePinnedIdx = curFocus != null ? navBar.pinnedIndexOf(curFocus) : -1;
        boolean restoreHomeBtn = curFocus == navBar.homeBtn();

        refreshProfile();
        navBar.rebuildPinned(adapter);
        appsOverlay.saveScroll();
        appsOverlay.rebuild(adapter);
        appsDirty = false;
        hero.rebuildDots(navBar.dotCount(),
                navBar.leftCount() + Math.min(focusedAppIndex, Math.max(0, Math.min(HomeTheme.PINNED_COUNT, adapter.appCount()) - 1)));
        navBar.wireFocusGraph(profilePane.firstAvatar(), settingsPane.firstTile(),
                inputsPane.firstTile(), appsOverlay.firstStripTile());

        if (adapter.appCount() > 0) {
            showHeroApp(Math.min(Math.max(0, focusedAppIndex), adapter.appCount() - 1), false);
        } else {
            hero.setFallbackTitle(R.string.app_name);
        }

        if (restorePinnedIdx >= 0) {
            View pv = navBar.pinnedViewAt(restorePinnedIdx);
            if (pv != null) pv.requestFocus();
        } else if (restoreHomeBtn) {
            navBar.homeBtn().requestFocus();
        }
    }

    private void applyFloatProgress(float p) {
        float clamped = HomeTheme.clamp01(p);
        navBar.applyFloat(p, mode == Mode.HOME);
        hero.applyFloat(clamped);
        if (mode == Mode.PROFILE) profilePane.applyFloat(p);
        if (mode == Mode.SETTINGS) settingsPane.applyFloat(p);
        if (mode == Mode.INPUTS) inputsPane.applyFloat(p);
        if (mode == Mode.HOME || mode == Mode.APPS) appsOverlay.applyFloat(p);
    }

    private void scheduleMode(Mode next) {
        if (pendingTabSwap != null) ui.removeCallbacks(pendingTabSwap);
        if (this.mode == next) {
            if (next == Mode.HOME) {
                appsOverlay.view().animate().cancel();
                appsOverlay.view().setVisibility(View.VISIBLE);
                appsOverlay.view().setAlpha(1f);
            } else if (next == Mode.PROFILE) {
                profilePane.view().animate().cancel();
                profilePane.view().setVisibility(View.VISIBLE);
                profilePane.view().setAlpha(1f);
            } else if (next == Mode.SETTINGS) {
                settingsPane.view().animate().cancel();
                settingsPane.view().setVisibility(View.VISIBLE);
                settingsPane.view().setAlpha(1f);
            } else if (next == Mode.INPUTS) {
                inputsPane.view().animate().cancel();
                inputsPane.view().setVisibility(View.VISIBLE);
                inputsPane.view().setAlpha(1f);
            }
            return;
        }
        appsOverlay.fadeSpotlightOut();
        inputsPane.clearSpotlight();
        if (mode == Mode.HOME || mode == Mode.APPS) appsOverlay.view().animate().alpha(0f).setDuration(90).start();
        if (mode == Mode.PROFILE) profilePane.view().animate().alpha(0f).setDuration(90).start();
        if (mode == Mode.SETTINGS) settingsPane.view().animate().alpha(0f).setDuration(90).start();
        if (mode == Mode.INPUTS) inputsPane.view().animate().alpha(0f).setDuration(90).start();
        pendingTabSwap = () -> setMode(next, true);
        ui.postDelayed(pendingTabSwap, 180);
    }

    private void setMode(Mode next, boolean animate) {
        if (pendingTabSwap != null) {
            ui.removeCallbacks(pendingTabSwap);
            pendingTabSwap = null;
        }
        if (this.mode == next && animate) return;
        Mode prev = this.mode;
        this.mode = next;

        // Always cancel any in-flight fade-out animators so they cannot overwrite alpha=1f after mode change!
        profilePane.view().animate().cancel();
        settingsPane.view().animate().cancel();
        inputsPane.view().animate().cancel();
        appsOverlay.view().animate().cancel();

        if (next == Mode.HOME) {
            if (prev == Mode.APPS && appsOverlay.view().getVisibility() == View.VISIBLE) {
                appsOverlay.saveScroll();
            }
            appsOverlay.resetActionScroll();
            navBar.applyActionsScroll(0f);
            navBar.view().setVisibility(View.VISIBLE);
            navBar.setLabelsEnabled(true);
            navBar.view().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            navBar.setMoreAppsSelected(false);
            navBar.setSettingsSelected(false);
            hero.view().setVisibility(View.VISIBLE);
            profilePane.setActive(false);
            settingsPane.setActive(false);
            inputsPane.setActive(false);
            inputsPane.clearSpotlight();
            appsOverlay.setActive(false);
            appsOverlay.fadeSpotlightOut();
            profilePane.view().setVisibility(View.GONE);
            settingsPane.view().setVisibility(View.GONE);
            inputsPane.view().setVisibility(View.GONE);
            if (appsDirty || !appsOverlay.hasBuilt()) {
                appsOverlay.rebuild(adapter);
                appsDirty = false;
            }
            appsOverlay.view().setVisibility(View.VISIBLE);
            appsOverlay.view().setTranslationY(0f);
            appsOverlay.view().setScaleX(1f);
            appsOverlay.view().setScaleY(1f);
            if (animate) {
                if (prev == Mode.APPS) {
                    // Single shared strip: DO NOT fade/swap — smoothly reverse spring 1 -> 0!
                    appsOverlay.view().setAlpha(1f);
                    spring.animateTo(0f);
                } else {
                    spring.snapTo(0f);
                    appsOverlay.applyFloat(0f);
                    appsOverlay.view().setAlpha(0f);
                    appsOverlay.view().animate().alpha(1f).setDuration(220).setInterpolator(HomeTheme.EASE).start();
                }
            } else {
                spring.snapTo(0f);
                appsOverlay.applyFloat(0f);
                appsOverlay.view().setAlpha(1f);
            }
            navBar.updateHomeVisual(navBar.homeBtn().hasFocus(), spring.target());
            navBar.wireFocusGraph(profilePane.firstAvatar(), settingsPane.firstTile(),
                    inputsPane.firstTile(), appsOverlay.firstStripTile());
        } else if (next == Mode.PROFILE) {
            appsOverlay.resetActionScroll();
            navBar.applyActionsScroll(0f);
            navBar.setLabelsEnabled(false);
            navBar.view().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            navBar.setMoreAppsSelected(false);
            navBar.setSettingsSelected(false);
            hero.view().setVisibility(View.VISIBLE);
            profilePane.setActive(true);
            settingsPane.setActive(false);
            inputsPane.setActive(false);
            inputsPane.clearSpotlight();
            appsOverlay.setActive(false);
            appsOverlay.clearSpotlight();
            profilePane.rebuild(navBar.profileBtn(), isTamil);
            appsOverlay.view().setVisibility(View.GONE);
            settingsPane.view().setVisibility(View.GONE);
            inputsPane.view().setVisibility(View.GONE);
            profilePane.view().setVisibility(View.VISIBLE);
            spring.snapTo(0f);
            profilePane.applyFloat(0f);
            profilePane.view().setAlpha(0f);
            profilePane.view().animate().alpha(1f).setDuration(220).setInterpolator(HomeTheme.EASE).start();
            navBar.updateHomeVisual(false, spring.target());
            navBar.wireFocusGraph(profilePane.firstAvatar(), settingsPane.firstTile(),
                    inputsPane.firstTile(), appsOverlay.firstStripTile());
        } else if (next == Mode.SETTINGS) {
            appsOverlay.resetActionScroll();
            navBar.applyActionsScroll(0f);
            navBar.setLabelsEnabled(false);
            navBar.view().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            navBar.setMoreAppsSelected(false);
            navBar.setSettingsSelected(true);
            hero.view().setVisibility(View.VISIBLE);
            profilePane.setActive(false);
            settingsPane.setActive(true);
            inputsPane.setActive(false);
            inputsPane.clearSpotlight();
            appsOverlay.setActive(false);
            appsOverlay.clearSpotlight();
            appsOverlay.view().setVisibility(View.GONE);
            profilePane.view().setVisibility(View.GONE);
            inputsPane.view().setVisibility(View.GONE);
            settingsPane.view().setVisibility(View.VISIBLE);
            settingsPane.view().scrollTo(0, 0);
            spring.snapTo(0f);
            settingsPane.view().setAlpha(0f);
            settingsPane.view().animate().alpha(1f).setDuration(220).setInterpolator(HomeTheme.EASE).start();
            navBar.updateHomeVisual(false, spring.target());
            navBar.wireFocusGraph(profilePane.firstAvatar(), settingsPane.firstTile(),
                    inputsPane.firstTile(), appsOverlay.firstStripTile());
        } else if (next == Mode.INPUTS) {
            appsOverlay.resetActionScroll();
            navBar.applyActionsScroll(0f);
            navBar.setLabelsEnabled(false);
            navBar.view().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            navBar.setMoreAppsSelected(false);
            navBar.setSettingsSelected(false);
            hero.view().setVisibility(View.VISIBLE);
            profilePane.setActive(false);
            settingsPane.setActive(false);
            inputsPane.rebuild(navBar.inputsBtn(), isTamil);
            inputsPane.setActive(true);
            appsOverlay.setActive(false);
            appsOverlay.clearSpotlight();
            appsOverlay.view().setVisibility(View.GONE);
            profilePane.view().setVisibility(View.GONE);
            settingsPane.view().setVisibility(View.GONE);
            inputsPane.view().setVisibility(View.VISIBLE);
            inputsPane.scrollView().scrollTo(0, 0);
            spring.snapTo(0f);
            inputsPane.applyFloat(0f);
            inputsPane.view().setAlpha(0f);
            inputsPane.view().animate().alpha(1f).setDuration(220).setInterpolator(HomeTheme.EASE).start();
            navBar.updateHomeVisual(false, spring.target());
            navBar.wireFocusGraph(profilePane.firstAvatar(), settingsPane.firstTile(),
                    inputsPane.firstTile(), appsOverlay.firstStripTile());
        } else if (next == Mode.APPS) {
            navBar.view().setVisibility(appsOverlay.isShowingFullGrid() ? View.GONE : View.VISIBLE);
            navBar.setLabelsEnabled(false);
            navBar.view().setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            navBar.setMoreAppsSelected(!appsFromHome);
            navBar.setSettingsSelected(false);
            navBar.updateHomeVisual(false, 1f);
            profilePane.setActive(false);
            settingsPane.setActive(false);
            inputsPane.setActive(false);
            inputsPane.clearSpotlight();
            profilePane.view().setVisibility(View.GONE);
            settingsPane.view().setVisibility(View.GONE);
            inputsPane.view().setVisibility(View.GONE);
            appsOverlay.setActive(true);
            if (appsDirty || !appsOverlay.hasBuilt()) {
                appsOverlay.rebuild(adapter);
                appsDirty = false;
            }
            appsOverlay.view().setVisibility(View.VISIBLE);
            appsOverlay.view().setAlpha(1f);
            appsOverlay.view().setTranslationY(0f);
            appsOverlay.view().setScaleX(1f);
            appsOverlay.view().setScaleY(1f);
            navBar.fadeSpotlightOut();
            if (animate) {
                if (prev != Mode.HOME) {
                    spring.snapTo(0f);
                    appsOverlay.applyFloat(0f);
                }
                spring.animateTo(1f);
            } else {
                spring.snapTo(1f);
                appsOverlay.applyFloat(1f);
                hero.view().setVisibility(View.GONE);
            }
            root.post(() -> {
                View target = appsOverlay.restoreFocusTarget();
                if (target != null) {
                    navBar.moreAppsBtn().setNextFocusDownId(target.getId());
                    target.requestFocus();
                }
            });
        }
    }

    private void openFullGridDirect(int focusIndex, Runnable onReady) {
        if (appsDirty || !appsOverlay.hasBuilt()) {
            appsOverlay.rebuild(adapter);
            appsDirty = false;
        }
        profilePane.setActive(false);
        settingsPane.setActive(false);
        inputsPane.setActive(false);
        inputsPane.clearSpotlight();
        profilePane.view().setVisibility(View.GONE);
        settingsPane.view().setVisibility(View.GONE);
        inputsPane.view().setVisibility(View.GONE);
        hero.view().setVisibility(View.GONE);
        mode = Mode.APPS;
        spring.snapTo(1f);
        appsOverlay.setActive(true);
        appsOverlay.view().setVisibility(View.VISIBLE);
        appsOverlay.view().setAlpha(1f);
        appsOverlay.view().setTranslationY(0f);
        appsOverlay.view().setScaleX(1f);
        appsOverlay.view().setScaleY(1f);
        appsOverlay.applyFloat(1f);
        appsOverlay.openFullGrid(focusIndex, onReady);
    }

    private void openOptions(int appIndex) {
        if (appIndex < 0 || appIndex >= adapter.appCount()) return;
        String pkg = adapter.packageAt(appIndex);
        boolean canUninstall = false;
        if (pkg != null) {
            try {
                android.content.pm.ApplicationInfo ai =
                        activity.getPackageManager().getApplicationInfo(pkg, 0);
                canUninstall = (ai.flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0;
            } catch (Exception ignored) {}
        }
        boolean showMoveToFront = (mode == Mode.APPS);
        optionsDrawer.open(appIndex, pkg, showMoveToFront, canUninstall, isTamil);
    }

    private void startMove(int appIndex) {
        // Reordering is strictly inside Your Apps & Games ONLY.
        // If triggered from Home dock or the apps strip, open Your Apps & Games and move there.
        if (mode != Mode.APPS || !appsOverlay.isShowingFullGrid()) {
            gridReturn = (mode == Mode.HOME) ? GridReturn.HOME_DOCK : GridReturn.STRIP;
            final String key = adapter.keyAt(appIndex);
            openFullGridDirect(appIndex, () -> {
                movingMode = true;
                movingKey = key;
                appsOverlay.showMoveHint(true, isTamil);
                highlightMovingTile();
            });
            return;
        }
        movingMode = true;
        movingKey = adapter.keyAt(appIndex);
        appsOverlay.showMoveHint(true, isTamil);
        highlightMovingTile();
    }

    private void stepMove(int delta, int keyCode) {
        if (movingKey == null) return;
        int cur = adapter.positionOf(movingKey);
        if (cur < 0) return;
        int max = Math.max(0, adapter.movableCount() - 1);
        int target = Math.max(0, Math.min(max, cur + delta));
        if (target == cur) return;
        playNavSound(keyCode);
        adapter.move(cur, target);
        refreshApps();
        highlightMovingTile();
    }

    private void playNavSound(int keyCode) {
        long now = android.os.SystemClock.uptimeMillis();
        if (now - lastNavSoundMs < 60L) return;
        lastNavSoundMs = now;
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:    root.playSoundEffect(SoundEffectConstants.NAVIGATION_UP); break;
            case KeyEvent.KEYCODE_DPAD_DOWN:  root.playSoundEffect(SoundEffectConstants.NAVIGATION_DOWN); break;
            case KeyEvent.KEYCODE_DPAD_LEFT:  root.playSoundEffect(SoundEffectConstants.NAVIGATION_LEFT); break;
            case KeyEvent.KEYCODE_DPAD_RIGHT: root.playSoundEffect(SoundEffectConstants.NAVIGATION_RIGHT); break;
        }
    }

    private void highlightMovingTile() {
        int idx = adapter.positionOf(movingKey);
        if (idx < 0) return;
        focusedAppIndex = idx;
        View target = mode == Mode.APPS ? appsOverlay.tileAt(idx) : tileOnHome(idx);
        float moveScale = (mode == Mode.APPS && appsOverlay.isShowingFullGrid()) ? 1.34f : 1.22f;
        if (target != null) {
            target.requestFocus();
            appsOverlay.scrollOverflowForApp(idx, true);
            target.post(() -> {
                target.animate().scaleX(moveScale).scaleY(moveScale).setDuration(120)
                        .setInterpolator(HomeTheme.EASE_ACCEL_DECEL).start();
                // Keep alpha=1f so offscreen layer clipping never cuts off the negative-margin bevel!
                target.setAlpha(1f);
                View dot = target.findViewWithTag("reorder_dot");
                if (dot != null) dot.setVisibility(View.VISIBLE);
                if (target instanceof ViewGroup && ((ViewGroup) target).getChildCount() > 1) {
                    View bv = ((ViewGroup) target).getChildAt(1);
                    bv.animate().cancel();
                    bv.setAlpha(1f);
                }
            });
        }
    }

    private void finishMove(boolean save) {
        String key = movingKey;
        movingMode = false;
        movingKey = null;
        if (save) actions.onSaveOrder();
        appsOverlay.showMoveHint(false, isTamil);
        refreshApps();
        int idx = adapter.positionOf(key);
        View v = mode == Mode.APPS ? appsOverlay.tileAt(idx) : tileOnHome(idx);
        if (v != null) {
            v.setAlpha(1f);
            v.requestFocus();
        }
    }

    private View tileOnHome(int appIndex) {
        View pv = navBar.pinnedViewAt(appIndex);
        return pv != null ? pv : appsOverlay.tileAt(appIndex);
    }

    private void showHeroApp(int index, boolean animate) {
        int activeDot = index < HomeTheme.PINNED_COUNT ? (navBar.leftCount() + index) : -1;
        hero.showApp(adapter, index, navBar.dotCount(), activeDot, animate);
    }

    private void showHeroSection(String title, int color, int dotIndex, boolean animate) {
        hero.showSection(title, color, navBar.dotCount(), dotIndex, animate);
    }

    private boolean isTamilLocale() {
        return activity.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("ta");
    }
}
