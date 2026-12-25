package com.elvan.tvhome;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The profile screen that covers Home: "Who's watching?" with one avatar per profile (like Google TV's account
 * screen), an editor to make a profile (a typed name, a character, a gradient).
 * Built in code from vector avatars, so there are no images to size.
 */
final class ProfilePicker extends FrameLayout {
    interface Listener {
        /** A profile was chosen: the screen is done. */
        void onChosen(Profiles.Profile profile);
    }

    private static final int BG = 0xFF0D0D0F, TEXT = 0xFFE8EAED, DIM = 0xFF9AA0A6, ACCENT = 0xFFE8EAED;
    private final Listener listener;
    private final Runnable onAddGoogleAccount;
    private final float d;
    private boolean editMode;
    /** Editor state. */
    private Profiles.Profile editing;
    private int shape, color;
    private boolean firstRun;
    private LinearLayout page;
    private EditText nameField;
    private View previewHost;

    ProfilePicker(Context context, Listener listener) {
        this(context, listener, null);
    }

    ProfilePicker(Context context, Listener listener, Runnable onAddGoogleAccount) {
        super(context);
        this.listener = listener;
        this.onAddGoogleAccount = onAddGoogleAccount;
        this.d = context.getResources().getDisplayMetrics().density;
        android.graphics.drawable.GradientDrawable backdrop = new android.graphics.drawable.GradientDrawable();
        backdrop.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        backdrop.setGradientCenter(0.5f, 0.35f);
        backdrop.setGradientRadius(680 * d);
        backdrop.setColors(new int[]{0xFF17181B, 0xFF101012, 0xFF0C0C0D});
        setBackground(backdrop);
        setClickable(true);
        setFocusable(false);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        // The TV's keyboard would open by itself over the name and take the arrow keys, so the window starts with it hidden
        // and the screen does not pan. That is only for the start: "always hidden" is applied every time the window gets
        // the focus back, and the keyboard's microphone opens the Google voice screen, so on coming back it hid the
        // keyboard and dropped the dictated text. After the first moment the window leaves the keyboard as it is.
        if (context instanceof android.app.Activity) {
            final android.view.Window window = ((android.app.Activity) context).getWindow();
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            postDelayed(() -> window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                    | android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED), 900);
        }
    }

    private boolean fromSettings;
    /** Only the first showing of the list slides in; the Edit toggle redraws it plainly. */
    private boolean entrance = true;

    // ---- entry points ------------------------------------------------------------------------------------------------
    /** First run: nobody yet, so ask for a name. Otherwise the list of people. */
    void start() {
        start(false);
    }

    /**
     * atLaunch: the TV has just started (or the launcher has), so the screen waits for its window to be in front before it
     * comes in. Opened by the owner from Home (the profile button) it comes in at once: no focus event follows then, and
     * waiting for one made the screen appear seconds after the tap.
     */
    void start(boolean atLaunch) {
        fromSettings = false;
        waitingToShow = false;
        setAlpha(1f);
        showChooser();
    }

    private boolean waitingToShow;
    private LinearLayout entranceCol, entranceRow;

    /** The texts fade in, then each picture rises in turn. */
    private void playEntrance() {
        LinearLayout col = entranceCol, row = entranceRow;
        if (col == null || row == null) return;
        entranceCol = entranceRow = null;
        for (int i = 0; i < col.getChildCount(); i++) {
            View v = col.getChildAt(i);
            if (v == row) continue;
            v.animate().alpha(1f).setStartDelay(60 + i * 60L).setDuration(520).start();
        }
        for (int i = 0; i < row.getChildCount(); i++) {
            View v = row.getChildAt(i);
            v.animate().alpha(1f).translationY(0f).setStartDelay(220 + i * 110L).setDuration(640)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus && waitingToShow) {
            // Within the first minute or so after power-on the boot animation may still be fading out: wait a little longer.
            boolean justBooted = android.os.SystemClock.elapsedRealtime() < 90_000;
            postDelayed(this::showNow, justBooted ? 1600 : 150);
        }
    }

    private void showNow() {
        if (!waitingToShow) return;
        waitingToShow = false;
        animate().alpha(1f).setDuration(650).setInterpolator(new android.view.animation.DecelerateInterpolator(1.4f)).start();
        playEntrance();
    }

    /** Open directly to edit a profile (p) or add one (null) from Settings. */
    void startEdit(Profiles.Profile p) {
        fromSettings = true;
        showEditor(p, false);
    }

    /** Back: out of the editor to the list. The list itself cannot be left without choosing someone. */
    boolean onBack() {
        if (busy || page == null) return true;
        if (Boolean.TRUE.equals(page.getTag())) {   // the editor
            if (firstRun) return true;
            hideKeyboard();
            if (fromSettings) {
                leaveToSettings();
                return true;
            }
            showChooser();
            return true;
        }
        if (editMode) {
            editMode = false;
            showChooser();
        }
        return true;
    }

    // ---- the list of people --------------------------------------------------------------------------------------------
    private void showChooser() {
        removeAllViews();
        LinearLayout col = column();
        page = col;
        col.setTag(Boolean.FALSE);
        col.addView(label(getContext().getString(R.string.app_name), 14, DIM, false), lp(0, 0, 0, 10));
        col.addView(label(getContext().getString(editMode ? R.string.profile_pick_edit : R.string.profile_whos), 30, TEXT, true),
                lp(0, 0, 0, 36));

        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        View first = null;
        Profiles.Profile active = Profiles.active(getContext());
        for (Profiles.Profile p : Profiles.list(getContext())) {
            android.graphics.drawable.Drawable avatar = Profiles.loadAvatarDrawable(getContext(), p, (int) (108 * d));
            View tile = tile(avatar, p.name, false);
            tile.setOnClickListener(v -> choose(p));
            tiles.put(p.id, tile);
            row.addView(tile, new LinearLayout.LayoutParams((int) (128 * d), ViewGroup.LayoutParams.WRAP_CONTENT));
            if (active != null && p.id.equals(active.id)) first = tile;
            else if (first == null && active == null) first = tile;
        }
        View add = tile(null, getContext().getString(R.string.profile_add), true);
        add.setOnClickListener(v -> {
            if (onAddGoogleAccount != null) onAddGoogleAccount.run();
        });
        row.addView(add, new LinearLayout.LayoutParams((int) (128 * d), ViewGroup.LayoutParams.WRAP_CONTENT));
        col.addView(row, lp(0, 0, 0, 40));

        TextView pill = button(getContext().getString(R.string.manage_accounts));
        pill.setOnClickListener(v -> {
            String[][] targets = {
                    {"com.android.tv.settings", "com.android.tv.settings.accounts.AccountSyncActivity"},
                    {"com.android.tv.settings", "com.android.tv.settings.accounts.AccountsActivity"},
            };
            for (String[] t : targets) {
                try {
                    getContext().startActivity(new android.content.Intent()
                            .setClassName(t[0], t[1])
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (Exception ignored) {}
            }
            try {
                getContext().startActivity(new android.content.Intent(android.provider.Settings.ACTION_SYNC_SETTINGS)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ignored) {
                try {
                    getContext().startActivity(new android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Exception ignored2) {}
            }
        });
        pill.setPadding((int) (28 * d), 0, (int) (28 * d), 0);
        pill.setMinWidth((int) (200 * d));
        col.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, (int) (46 * d)));
        addView(col, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        unclip(this);
        (first != null ? first : add).requestFocus();
        if (entrance) {
            // The first showing (after boot) comes in rather than appearing: the texts fade, each picture rises in turn.
            entrance = false;
            entranceCol = col;
            entranceRow = row;
            for (int i = 0; i < col.getChildCount(); i++) if (col.getChildAt(i) != row) col.getChildAt(i).setAlpha(0f);
            for (int i = 0; i < row.getChildCount(); i++) {
                row.getChildAt(i).setAlpha(0f);
                row.getChildAt(i).setTranslationY(30 * d);
            }
            if (!waitingToShow) playEntrance();
        }
    }

    private final java.util.Map<String, View> tiles = new java.util.HashMap<>();
    private boolean busy;

    private void choose(Profiles.Profile p) {
        Profiles.setActive(getContext(), p.id);
        View tile = tiles.get(p.id);
        finish(p, tile instanceof ViewGroup ? ((ViewGroup) tile).getChildAt(0) : null);
    }

    /**
     * The welcome, as part of choosing: the rest of the screen fades away while the chosen picture glides to the middle
     * and grows, and "வணக்கம், name" rises in under it. Then the launcher is told, and the screen leaves.
     */
    void finish(Profiles.Profile p, View face) {
        if (busy) return;
        busy = true;
        hideKeyboard();
        final View stage = page;
        if (face == null) face = previewHost;
        if (stage == null || face == null || face.getWidth() == 0) {
            listener.onChosen(p);
            return;
        }
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
        int[] f = new int[2], me = new int[2];
        face.getLocationInWindow(f);
        getLocationInWindow(me);
        final int w = face.getWidth(), h = face.getHeight();
        final android.graphics.drawable.Drawable bigDraw = Profiles.loadAvatarDrawable(getContext(), p, w);
        final View big;
        if (bigDraw instanceof ProfileAvatar) {
            big = new AvatarView(getContext(), p.shape, p.color, false);
        } else {
            android.widget.ImageView iv = new android.widget.ImageView(getContext());
            iv.setImageDrawable(bigDraw);
            big = iv;
        }
        LayoutParams lp = new LayoutParams(w, h);
        lp.leftMargin = f[0] - me[0];
        lp.topMargin = f[1] - me[1];
        addView(big, lp);
        stage.animate().alpha(0f).setDuration(240).start();
        final float scale = 1.35f;
        float dx = getWidth() / 2f - (lp.leftMargin + w / 2f);
        float dy = getHeight() / 2f - 24 * d - (lp.topMargin + h / 2f);
        big.animate().translationX(dx).translationY(dy).scaleX(scale).scaleY(scale).setDuration(560)
                .setInterpolator(new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)).start();
        // The greeting: the word dimmer, the name bold, rising into place.
        String lead = getContext().getString(R.string.profile_welcome_lead);
        android.text.SpannableString text = new android.text.SpannableString(lead + " " + p.name);
        text.setSpan(new android.text.style.ForegroundColorSpan(0xB3FFFFFF), 0, lead.length(), 0);
        text.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), lead.length() + 1, text.length(), 0);
        TextView greet = label("", 28, TEXT, false);
        greet.setText(text);
        LayoutParams gp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gp.gravity = Gravity.CENTER_HORIZONTAL | Gravity.TOP;
        gp.topMargin = (int) (getHeight() / 2f - 24 * d + h * scale / 2f + 22 * d);
        addView(greet, gp);
        greet.setAlpha(0f);
        greet.setTranslationY(16 * d);
        greet.animate().alpha(1f).translationY(0f).setStartDelay(260).setDuration(460)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        postDelayed(() -> listener.onChosen(p), 480);
    }

    // ---- the editor ------------------------------------------------------------------------------------------------
    private void showEditor(Profiles.Profile p, boolean first) {
        removeAllViews();
        editing = p;
        firstRun = first;
        shape = p == null ? (int) (Math.random() * ProfileAvatar.CHARACTERS) : p.shape;
        color = p == null ? (int) (Math.random() * ProfileAvatar.GRADIENTS.length) : p.color;
        LinearLayout col = column();
        page = col;
        col.setTag(Boolean.TRUE);
        col.addView(label(getContext().getString(first ? R.string.profile_first : p == null ? R.string.profile_new : R.string.profile_edit_one),
                26, TEXT, true), lp(0, 0, 0, 18));

        previewHost = new FrameLayout(getContext());
        col.addView(previewHost, new LinearLayout.LayoutParams((int) (88 * d), (int) (88 * d)));
        refreshPreview();

        nameField = new EditText(getContext());
        nameField.setText(p == null ? "" : p.name);
        nameField.setHint(R.string.profile_name_hint);
        nameField.setHintTextColor(DIM);
        nameField.setTextColor(TEXT);
        nameField.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        nameField.setTypeface(UiFont.get(getContext(), R.string.font_regular));
        nameField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameField.setSingleLine(true);
        nameField.setIncludeFontPadding(false);
        nameField.setGravity(Gravity.CENTER);
        nameField.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
        nameField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        nameField.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        // On a TV the keyboard takes over the arrow keys, so it opens only when OK is pressed on the name, not on focus.
        nameField.setShowSoftInputOnFocus(false);
        // An editable text swallows Down (it moves its cursor), so the way on to the shapes and Save is done here.
        nameField.setOnKeyListener((v, keyCode, event) -> {
            if (keyCode != KeyEvent.KEYCODE_DPAD_DOWN || event.getAction() != KeyEvent.ACTION_DOWN) return false;
            View next = v.focusSearch(View.FOCUS_DOWN);
            if (next != null) next.requestFocus();
            return true;
        });
        nameField.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(nameField, 0);
        });
        nameField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Profiles.MAX_NAME)});
        nameField.setBackground(focusBg(0x22FFFFFF, 0x44FFFFFF, 26));
        nameField.setPadding((int) (24 * d), 0, (int) (24 * d), 0);
        nameField.setOnEditorActionListener((v, action, event) -> {
            hideKeyboard();
            return true;
        });
        col.addView(nameField, new LinearLayout.LayoutParams((int) (340 * d), (int) (52 * d)) {{
            topMargin = (int) (16 * d);
            gravity = Gravity.CENTER_HORIZONTAL;
        }});

        // The shapes, then the colours.
        LinearLayout shapes = new LinearLayout(getContext());
        shapes.setGravity(Gravity.CENTER);
        shapes.setClipChildren(false);
        shapes.setClipToPadding(false);
        for (int i = 0; i < ProfileAvatar.CHARACTERS; i++) {
            final int s = i;
            AvatarView v = new AvatarView(getContext(), s, color, true);
            v.setFocusable(true);
            v.setOnClickListener(x -> {
                shape = s;
                refreshPreview();
                refreshShapes();
            });
            v.setOnFocusChangeListener((x, f) -> {
                x.animate().scaleX(f ? 1.15f : 1f).scaleY(f ? 1.15f : 1f).setDuration(120).start();
                x.invalidate();
            });
            shapes.addView(v, new LinearLayout.LayoutParams((int) (54 * d), (int) (54 * d)) {{ leftMargin = rightMargin = (int) (4 * d); }});
        }
        shapes.setTag("shapes");
        col.addView(shapes, lp(0, 20, 0, 0));
        LinearLayout colors = new LinearLayout(getContext());
        colors.setGravity(Gravity.CENTER);
        colors.setClipChildren(false);
        colors.setClipToPadding(false);
        for (int i = 0; i < ProfileAvatar.GRADIENTS.length; i++) {
            final int c = i;
            View v = new View(getContext()) {
                @Override
                protected void onDraw(Canvas canvas) {
                    Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                    float cx = getWidth() / 2f;
                    float cy = getHeight() / 2f;
                    float r = Math.min(getWidth(), getHeight()) / 2f;
                    paint.setShader(ProfileAvatar.gradientShader(c, new RectF(0, 0, getWidth(), getHeight())));
                    canvas.drawCircle(cx, cy, r - 1.5f * d, paint);
                    paint.setShader(null);
                    if (color == c || isFocused()) {
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(3 * d);
                        paint.setColor(color == c ? 0xFFFFFFFF : 0x80FFFFFF);
                        canvas.drawCircle(cx, cy, r - 1.5f * d, paint);
                    }
                }
            };
            v.setFocusable(true);
            v.setOnClickListener(x -> {
                color = c;
                refreshPreview();
                refreshShapes();
                colors.invalidate();
                for (int k = 0; k < colors.getChildCount(); k++) colors.getChildAt(k).invalidate();
            });
            // Moving over the colours only moves the focus; a colour is chosen with OK, like the character.
            v.setOnFocusChangeListener((x, f) -> {
                x.animate().scaleX(f ? 1.15f : 1f).scaleY(f ? 1.15f : 1f).setDuration(120).start();
                x.invalidate();
            });
            colors.addView(v, new LinearLayout.LayoutParams((int) (40 * d), (int) (40 * d)) {{ leftMargin = rightMargin = (int) (6 * d); }});
        }
        col.addView(colors, lp(0, 12, 0, 0));

        LinearLayout buttons = new LinearLayout(getContext());
        buttons.setGravity(Gravity.CENTER);
        TextView save = button(getContext().getString(R.string.profile_save));
        save.setOnClickListener(v -> save());
        buttons.addView(save, new LinearLayout.LayoutParams((int) (150 * d), (int) (46 * d)) {{ leftMargin = rightMargin = (int) (6 * d); }});
        if (!first) {
            TextView cancel = button(getContext().getString(R.string.profile_cancel));
            cancel.setOnClickListener(v -> {
                hideKeyboard();
                if (fromSettings) leaveToSettings();
                else showChooser();
            });
            buttons.addView(cancel, new LinearLayout.LayoutParams((int) (150 * d), (int) (46 * d)) {{ leftMargin = rightMargin = (int) (6 * d); }});
        }
        if (!first && p != null && Profiles.list(getContext()).size() > 1) {
            TextView del = button(getContext().getString(R.string.profile_delete));
            del.setOnClickListener(v -> {
                Profiles.delete(getContext(), p.id);
                hideKeyboard();
                if (fromSettings) leaveToSettings();
                else showChooser();
            });
            buttons.addView(del, new LinearLayout.LayoutParams((int) (170 * d), (int) (46 * d)) {{ leftMargin = rightMargin = (int) (6 * d); }});
        }
        col.addView(buttons, lp(0, 22, 0, 0));
        addView(col, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        unclip(this);
        nameField.requestFocus();
        refreshShapes();
    }

    private void save() {
        String name = Profiles.clean(nameField.getText().toString());
        if (name.isEmpty()) {
            nameField.requestFocus();
            nameField.setHintTextColor(0xFFF28B82);
            return;
        }
        hideKeyboard();
        Profiles.Profile saved;
        if (editing == null) {
            saved = Profiles.add(getContext(), name, shape, color);
        } else {
            Profiles.update(getContext(), editing.id, name, shape, color);
            saved = new Profiles.Profile(editing.id, name, shape, color);
        }
        if (firstRun || editing == null) {
            Profiles.setActive(getContext(), saved.id);
            finish(saved, null);
        } else if (fromSettings) {
            leaveToSettings();
        } else {
            showChooser();
        }
    }

    /** Opened from Settings: the editor is the whole job, so leaving it closes the screen (the launcher gets the profile in use). */
    private void leaveToSettings() {
        Profiles.Profile act = Profiles.active(getContext());
        if (act != null) listener.onChosen(act);
        else showChooser();
    }

    private void refreshPreview() {
        ((FrameLayout) previewHost).removeAllViews();
        ((FrameLayout) previewHost).addView(new AvatarView(getContext(), shape, color, false),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** The shape choices wear the colour chosen. */
    private void refreshShapes() {
        View shapes = page == null ? null : page.findViewWithTag("shapes");
        if (!(shapes instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout) shapes;
        for (int i = 0; i < row.getChildCount(); i++) {
            ((AvatarView) row.getChildAt(i)).set(i, color, i == shape);
        }
    }

    // ---- pieces ------------------------------------------------------------------------------------------------------
    /** A view that grows when focused (or draws a ring) must not be cut off by the box of the row it is in. */
    private static void unclip(View v) {
        if (!(v instanceof ViewGroup)) return;
        ViewGroup g = (ViewGroup) v;
        g.setClipChildren(false);
        g.setClipToPadding(false);
        for (int i = 0; i < g.getChildCount(); i++) unclip(g.getChildAt(i));
    }

    private LinearLayout column() {
        LinearLayout col = new LinearLayout(getContext());
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        return col;
    }

    private LinearLayout.LayoutParams lp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.setMargins((int) (l * d), (int) (t * d), (int) (r * d), (int) (b * d));
        return p;
    }

    private TextView label(String text, int sp, int color, boolean bold) {
        TextView t = new TextView(getContext());
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setGravity(Gravity.CENTER);
        t.setIncludeFontPadding(false);
        t.setTypeface(UiFont.get(getContext(), bold ? R.string.font_medium : R.string.font_regular));
        return t;
    }

    /** One person in the list: the avatar and the name under it; the "add" tile has a plus instead. */
    private View tile(android.graphics.drawable.Drawable avatar, String name, boolean plus) {
        LinearLayout t = new LinearLayout(getContext());
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setFocusable(true);
        t.setClickable(true);
        t.setClipChildren(false);
        t.setClipToPadding(false);
        View face;
        final View ringView;
        final View glowView;
        if (plus) {
            FrameLayout wrap = new FrameLayout(getContext());
            wrap.setClipChildren(false);
            View glow = new View(getContext());
            glow.setBackground(makeRadialGlow(0x66FFFFFF));
            glow.setAlpha(0f);
            int gp = (int) (16 * d);
            wrap.addView(glow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) {{
                setMargins(-gp, -gp, -gp, -gp);
            }});
            View circle = new View(getContext());
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
            bg.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            bg.setColor(0xFF28292D);
            circle.setBackground(bg);
            wrap.addView(circle, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            android.widget.ImageView plusIcon = new android.widget.ImageView(getContext());
            plusIcon.setImageResource(R.drawable.ic_menu_add);
            plusIcon.setColorFilter(0xFFE8EAED);
            int iconPad = (int) (34 * d);
            wrap.addView(plusIcon, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) {{
                setMargins(iconPad, iconPad, iconPad, iconPad);
            }});
            wrap.setTag(new Object[]{bg, plusIcon});
            face = wrap;
            ringView = null;
            glowView = glow;
        } else if (avatar instanceof ProfileAvatar) {
            FrameLayout wrap = new FrameLayout(getContext());
            wrap.setClipChildren(false);
            View glow = new View(getContext());
            glow.setBackground(makeRadialGlow(0x66FFFFFF));
            glow.setAlpha(0f);
            int gp = (int) (16 * d);
            wrap.addView(glow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) {{
                setMargins(-gp, -gp, -gp, -gp);
            }});
            wrap.addView(new AvatarView(getContext(), (ProfileAvatar) avatar),
                    new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            face = wrap;
            ringView = null;
            glowView = glow;
        } else {
            FrameLayout wrap = new FrameLayout(getContext());
            wrap.setClipChildren(false);
            int glowColor = sampleGlowColor(avatar);
            View glow = new View(getContext());
            glow.setBackground(makeRadialGlow(glowColor));
            glow.setAlpha(0f);
            int gp = (int) (16 * d);
            wrap.addView(glow, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) {{
                setMargins(-gp, -gp, -gp, -gp);
            }});
            android.widget.ImageView iv = new android.widget.ImageView(getContext());
            iv.setImageDrawable(avatar);
            iv.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            int pad = (int) (4 * d);
            wrap.addView(iv, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) {{
                setMargins(pad, pad, pad, pad);
            }});
            View restRing = new View(getContext());
            restRing.setBackgroundResource(R.drawable.avatar_rest_ring);
            wrap.addView(restRing, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) {{
                setMargins(pad, pad, pad, pad);
            }});
            View ring = new View(getContext());
            ring.setBackgroundResource(R.drawable.avatar_focus_ring);
            ring.setAlpha(0f);
            wrap.addView(ring, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            face = wrap;
            ringView = ring;
            glowView = glow;
        }
        t.addView(face, new LinearLayout.LayoutParams((int) (104 * d), (int) (104 * d)) {{ topMargin = (int) (6 * d); }});
        TextView label = label(shortLabel(name), 16, DIM, false);
        label.setSingleLine(true);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(label, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT) {{ topMargin = (int) (10 * d); }});
        t.setOnFocusChangeListener((x, f) -> {
            face.animate().scaleX(f ? 1.12f : 1f).scaleY(f ? 1.12f : 1f).setDuration(120).start();
            if (ringView != null) ringView.animate().alpha(f ? 1f : 0f).setDuration(120).start();
            if (glowView != null) glowView.animate().alpha(f ? 1f : 0f).setDuration(120).start();
            if (plus && face.getTag() instanceof Object[]) {
                Object[] parts = (Object[]) face.getTag();
                android.graphics.drawable.GradientDrawable bg = (android.graphics.drawable.GradientDrawable) parts[0];
                android.widget.ImageView plusIcon = (android.widget.ImageView) parts[1];
                bg.setColor(f ? 0xFFE8EAED : 0xFF28292D);
                plusIcon.setColorFilter(f ? 0xFF1A1B1E : 0xFFE8EAED);
            }
            label.setTextColor(f ? TEXT : DIM);
            face.setSelected(f);
            face.invalidate();
        });
        return t;
    }

    private static String shortLabel(String name) {
        if (name == null) return "";
        String t = name.trim();
        if (t.length() <= 13) return t;
        int space = t.indexOf(' ');
        return space > 0 ? t.substring(0, space) : t;
    }

    private android.graphics.drawable.GradientDrawable makeRadialGlow(int color) {
        android.graphics.drawable.GradientDrawable gd = new android.graphics.drawable.GradientDrawable();
        gd.setGradientType(android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT);
        gd.setGradientRadius(68 * d);
        int soft = (color & 0x00FFFFFF) | 0x4D000000;
        gd.setColors(new int[]{soft, soft & 0x00FFFFFF});
        return gd;
    }

    /** Picks a soft ambient glow color from the avatar photo, or crisp white if dark/monochrome. */
    private static int sampleGlowColor(android.graphics.drawable.Drawable d) {
        if (d instanceof android.graphics.drawable.BitmapDrawable) {
            android.graphics.Bitmap bmp = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
            if (bmp != null && !bmp.isRecycled()) {
                float[] hsv = new float[3];
                int stepX = Math.max(1, bmp.getWidth() / 12);
                int stepY = Math.max(1, bmp.getHeight() / 12);
                long rSum = 0, gSum = 0, bSum = 0, count = 0;
                for (int y = 0; y < bmp.getHeight(); y += stepY) {
                    for (int x = 0; x < bmp.getWidth(); x += stepX) {
                        int c = bmp.getPixel(x, y);
                        if (Color.alpha(c) < 128) continue;
                        Color.colorToHSV(c, hsv);
                        if (hsv[1] > 0.25f && hsv[2] > 0.25f) {
                            rSum += Color.red(c);
                            gSum += Color.green(c);
                            bSum += Color.blue(c);
                            count++;
                        }
                    }
                }
                if (count > 0) {
                    return Color.argb(0x88, (int) (rSum / count), (int) (gSum / count), (int) (bSum / count));
                }
            }
        }
        return 0x66FFFFFF;
    }

    private TextView button(String text) {
        TextView b = label(text, 16, TEXT, true);
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(focusBg(0x22FFFFFF, 0xFFE8EAED, 23));
        b.setTextColor(new android.content.res.ColorStateList(new int[][]{{android.R.attr.state_focused}, {}},
                new int[]{0xFF202124, TEXT}));
        return b;
    }

    private android.graphics.drawable.Drawable focusBg(int normal, int focused, int radiusDp) {
        android.graphics.drawable.StateListDrawable s = new android.graphics.drawable.StateListDrawable();
        GradientDrawable f = new GradientDrawable();
        f.setColor(focused);
        f.setCornerRadius(radiusDp * d);
        GradientDrawable n = new GradientDrawable();
        n.setColor(normal);
        n.setCornerRadius(radiusDp * d);
        s.addState(new int[]{android.R.attr.state_focused}, f);
        s.addState(new int[]{}, n);
        return s;
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && nameField != null) imm.hideSoftInputFromWindow(nameField.getWindowToken(), 0);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        return super.dispatchKeyEvent(event);
    }

    /** A profile's picture as a view: also the plain "+" circle (shape -1), and the shape choices of the editor (small, ringed when chosen). */
    private static final class AvatarView extends View {
        private int shape, color;
        private boolean choice, chosen;
        private ProfileAvatar fixed;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();

        AvatarView(Context c, int shape, int color, boolean choice) {
            super(c);
            set(shape, color, false);
            this.choice = choice;
        }

        AvatarView(Context c, ProfileAvatar avatar) {
            super(c);
            this.fixed = avatar;
        }

        void set(int shape, int color, boolean chosen) {
            this.shape = shape;
            this.color = color;
            this.chosen = chosen;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float d = getResources().getDisplayMetrics().density;
            RectF b = new RectF(0, 0, getWidth(), getHeight());
            if (fixed != null) {
                fixed.setBounds(0, 0, getWidth(), getHeight());
                fixed.draw(canvas);
            } else if (shape < 0) {   // the "add" tile: a dark circle with a plus
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xFF2A2B2E);
                canvas.drawCircle(b.centerX(), b.centerY(), Math.min(b.width(), b.height()) / 2f, paint);
                paint.setColor(0xFFE8EAED);
                float g = b.width() * 0.3f, t = 3 * d;
                canvas.drawRoundRect(b.centerX() - g / 2, b.centerY() - t / 2, b.centerX() + g / 2, b.centerY() + t / 2, t, t, paint);
                canvas.drawRoundRect(b.centerX() - t / 2, b.centerY() - g / 2, b.centerX() + t / 2, b.centerY() + g / 2, t, t, paint);
            } else {
                ProfileAvatar a = new ProfileAvatar(getContext(), shape, color, 0);
                a.setBounds(0, 0, getWidth(), getHeight());
                a.draw(canvas);
            }
            if (isSelected() || isFocused() || chosen) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(3 * d);
                paint.setColor(chosen || isSelected() ? 0xFFFFFFFF : 0x80FFFFFF);
                canvas.drawCircle(b.centerX(), b.centerY(), Math.min(b.width(), b.height()) / 2f - 1.5f * d, paint);
            }
        }
    }
}
