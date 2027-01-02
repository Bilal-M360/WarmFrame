package com.noslop.nightfilter;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.AppOpsManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.function.IntConsumer;

public class MainActivity extends Activity implements SharedPreferences.OnSharedPreferenceChangeListener {

    // ---- Look & feel ----
    // Palette: set in applyPalette(). With "Wallpaper" (Android 12+) it follows the system's
    // Material You colours; otherwise surfaces get a light tint of the chosen accent.
    private int BG = 0xFF0D0D12;
    private int SURFACE = 0xFF17171F;
    private int SURFACE_2 = 0xFF24242E;
    private int TEXT = 0xFFF2F2F5;
    private int MUTED = 0xFF9A9AA8;
    // Accent colour, chosen in Customise (default pink). Set in onCreate.
    private int ACCENT = 0xFFE53935;
    private int ACCENT_LIGHT = 0xFFFF5A52;

    private static final String[] ACCENT_NAMES = {"Red", "Orange", "Pink", "Purple", "Blue", "Teal", "Green", "Grey"};
    private static final int[] ACCENTS = {0xFFE53935, 0xFFF57C00, 0xFFD81B60, 0xFF8E24AA,
            0xFF1E88E5, 0xFF00897B, 0xFF43A047, 0xFF757575};

    private static final int TEMP_STEPS = (Prefs.TEMP_MAX - Prefs.TEMP_RED) / 100; // last step = pure red

    // Built-in presets: name, {temperature, intensity, dim}
    private static final String[] PRESET_NAMES = {"Evening", "Night", "Bedtime", "Max block"};
    private static final int[][] PRESET_VALUES = {
            {3000, 45, 0}, {1500, 100, 0}, {1100, 100, 30}, {Prefs.TEMP_RED, 100, 40}};

    private TextView powerBtn, snoozeBtn;
    /** The on/off card: status text plus, while the filter is on, a Snooze chip. */
    private LinearLayout powerCard;
    private TextView tempValue, intensityValue, dimValue, blueLabel;
    private SeekBar tempBar, intensityBar, dimBar;
    private TextView lockBtn, saveBtn;
    private LinearLayout presetBox;
    private final List<TextView> presetChips = new ArrayList<>();
    private final List<int[]> presetChipValues = new ArrayList<>();
    private final List<Integer> presetChipSlots = new ArrayList<>(); // 0 = built-in
    private final List<String> presetChipKeys = new ArrayList<>();   // "b:Night" or "c:2"
    private boolean editMode;
    private TextView editBtn, addBtn;
    private String presetSig = "";

    private final TextView[] schedBtns = new TextView[3]; // Off, Sunset to sunrise, Fixed times
    private LinearLayout fixedRow, sunRow;
    private TextView fixedOnBtn, fixedOffBtn, scheduleStatus, exactAlarmBtn;
    private EditText placeInput;
    private Switch keepNotifSwitch, fadesSwitch, pauseSwitch;
    private TextView keepNotifHint;

    /** The description under "Keep controls in notifications" matches the switch's current state. */
    private void updateKeepNotifHint(boolean on) {
        if (keepNotifHint == null) return;
        keepNotifHint.setText(on
                ? "The on/off buttons stay in your notifications, even when the filter is off."
                : "The on/off buttons only appear in your notifications while the filter is on.");
    }
    private TextView pauseAccessBtn, pauseChooseBtn;
    private boolean chooseAppsAfterAccess;
    private final TextView[] colBtns = new TextView[2];
    private LinearLayout colRow;

    private final LinearLayout[] iconCells = new LinearLayout[AppIcons.NAMES.length];

    private LinearLayout setupPermCard;
    private TextView overlayBtn, notifBtn, batteryBtn;

    private LinearLayout advancedBox;
    private TextView advancedToggle, a11yStatus, restoreBtn;

    private LinearLayout setupCard, tabRow, colourPage, settingsPage, customisePage;
    private TextView step1Btn, step2Btn, step3Btn, finishBtn;
    private static final int PAGES = 2; // Colour, Settings (Customise opens from the palette icon)
    /** Full-screen Customise page shown over the main screen when the cog is tapped. */
    private LinearLayout customiseLayer;
    private final TextView[] tabs = new TextView[PAGES];
    // Swipeable pages: a horizontal strip of four scrolling pages that follows your finger.
    private ScrollView setupScroll;
    private android.widget.FrameLayout pagerFrame;
    private LinearLayout strip;
    private final ScrollView[] pageScrolls = new ScrollView[PAGES];
    private int pageWidth;
    private int currentTab;

    private boolean updatingUi;
    /** Turn the filter on automatically once the overlay permission has been granted. */
    private boolean turnOnAfterGrant;
    private AppOpsManager.OnOpChangedListener overlayWatcher;
    private boolean askedNotifOnce;

    @Override
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String crash = Prefs.get(this).getString("last_crash", null);
        if (crash != null) {
            showCrashReport(crash);
            return;
        }
        applyPalette();
        if (Build.VERSION.SDK_INT < 35) {
            getWindow().setStatusBarColor(BG);
            getWindow().setNavigationBarColor(BG);
        }
        int pad = dp(18);

        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(BG);
        outer.setOnApplyWindowInsetsListener(this::padForBars); // clear of status/nav bars and keyboard

        // ----- Header: title, credit, power button, snooze, tabs -----
        LinearLayout header = vbox();
        header.setPadding(pad, dp(14), pad, 0);
        outer.addView(header);

        LinearLayout titleRow = hbox();
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(titleRow);
        // Logo: the app icon in a rounded accent badge, then a clean "WarmFrame" wordmark.
        android.widget.FrameLayout badge = new android.widget.FrameLayout(this);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(ACCENT);
        badgeBg.setCornerRadius(dp(10));
        badge.setBackground(badgeBg);
        ImageView moon = new ImageView(this);
        moon.setImageResource(R.drawable.ic_moon);
        moon.setColorFilter(0xFFFFFFFF);
        android.widget.FrameLayout.LayoutParams moonLp = new android.widget.FrameLayout.LayoutParams(dp(24), dp(24));
        moonLp.gravity = Gravity.CENTER;
        badge.addView(moon, moonLp);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        badgeLp.setMargins(0, 0, dp(10), 0);
        titleRow.addView(badge, badgeLp);
        TextView title = text("WarmFrame", 25, TEXT, false);
        title.setTypeface(logoFont());
        title.setLetterSpacing(-0.02f);
        title.setIncludeFontPadding(false);
        titleRow.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ImageView cog = new ImageView(this);
        cog.setImageResource(R.drawable.ic_palette); // palette = Customise (the Settings tab has the settings)
        cog.setColorFilter(MUTED);
        cog.setContentDescription("Customise");
        cog.setPadding(dp(3), dp(3), dp(3), dp(3));
        cog.setOnClickListener(v -> showCustomise(true));
        titleRow.addView(cog, new LinearLayout.LayoutParams(dp(30), dp(30)));
        ImageView about = new ImageView(this);
        about.setImageResource(R.drawable.ic_info);
        about.setColorFilter(MUTED);
        about.setContentDescription("About and tips");
        about.setPadding(dp(2), dp(2), dp(2), dp(2));
        about.setOnClickListener(v -> showAbout());
        LinearLayout.LayoutParams alpAbout = new LinearLayout.LayoutParams(dp(30), dp(30));
        alpAbout.setMargins(dp(12), 0, 0, 0); // tips, version and "Made by Bilal Mirza" live in here
        titleRow.addView(about, alpAbout);

        powerCard = vbox();
        powerCard.setGravity(Gravity.CENTER_HORIZONTAL);
        powerCard.setPadding(dp(16), dp(16), dp(16), dp(16));
        powerCard.setOnClickListener(v -> onPowerTapped());
        header.addView(powerCard, margins(0, dp(16), 0, dp(4)));
        powerBtn = text("", 19, TEXT, false);
        powerBtn.setGravity(Gravity.CENTER);
        powerCard.addView(powerBtn);
        // Snooze: a small chip inside the card, only while the filter is on.
        snoozeBtn = text("Snooze", 13, 0xFFFFFFFF, false);
        android.graphics.drawable.Drawable pause = getDrawable(R.drawable.ic_pause).mutate();
        pause.setTint(0xFFFFFFFF);
        pause.setBounds(0, 0, dp(15), dp(15));
        snoozeBtn.setCompoundDrawables(pause, null, null, null);
        snoozeBtn.setCompoundDrawablePadding(dp(5));
        snoozeBtn.setGravity(Gravity.CENTER_VERTICAL);
        snoozeBtn.setPadding(dp(14), dp(6), dp(16), dp(6));
        GradientDrawable chip = new GradientDrawable();
        chip.setCornerRadius(dp(16));
        chip.setStroke(dp(1), 0xB3FFFFFF);
        snoozeBtn.setBackground(chip);
        snoozeBtn.setOnClickListener(v -> chooseSnooze());
        snoozeBtn.setContentDescription("Snooze the filter");
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chipLp.setMargins(0, dp(10), 0, 0);
        powerCard.addView(snoozeBtn, chipLp);
        snoozeBtn.setVisibility(View.GONE);

        tabRow = hbox();
        header.addView(tabRow, margins(0, dp(8), 0, 0));
        tabs[0] = tab("Colour", 0);
        tabs[1] = tab("Settings", 1);

        View divider = new View(this);
        divider.setBackgroundColor(0x22FFFFFF);
        outer.addView(divider, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));

        // ----- Pages -----
        colourPage = page(pad);
        buildColourPage(colourPage);
        customisePage = page(pad);
        buildAccentCard(customisePage);
        settingsPage = page(pad);
        buildSettingsPage(settingsPage); // also adds Feel, Preset layout and App icon to Customise

        // First-run setup has its own scroll area.
        setupScroll = new ScrollView(this);
        setupScroll.addView(buildSetupCard(pad));
        outer.addView(setupScroll, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // The four tab pages side by side; the strip slides left/right as you swipe.
        pagerFrame = new android.widget.FrameLayout(this);
        strip = hbox();
        LinearLayout[] pageList = {colourPage, settingsPage};
        for (int i = 0; i < PAGES; i++) {
            ScrollView sv = new ScrollView(this);
            sv.setFillViewport(true);
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(pageList[i]);
            pageScrolls[i] = sv;
            strip.addView(sv, new LinearLayout.LayoutParams(1, LinearLayout.LayoutParams.MATCH_PARENT));
        }
        pagerFrame.addView(strip, new android.widget.FrameLayout.LayoutParams(PAGES,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT));
        pagerFrame.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int w = r - l;
            if (w > 0 && w != pageWidth) v.post(() -> sizePages(w));
        });
        outer.addView(pagerFrame, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        // Customise: its own full-screen page, opened from the cog, closed with the back arrow or Back.
        customiseLayer = vbox();
        customiseLayer.setBackgroundColor(BG);
        customiseLayer.setClickable(true); // don't let taps fall through to the main screen
        customiseLayer.setOnApplyWindowInsetsListener(this::padForBars);
        LinearLayout bar = hbox();
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(pad - dp(8), dp(10), pad, dp(6));
        TextView back = text("\u2190", 24, TEXT, false);
        back.setPadding(dp(8), dp(4), dp(14), dp(4));
        back.setContentDescription("Back");
        back.setOnClickListener(v -> showCustomise(false));
        bar.addView(back);
        bar.addView(text("Customise", 20, TEXT, true));
        customiseLayer.addView(bar);
        ScrollView cs = new ScrollView(this);
        cs.setVerticalScrollBarEnabled(false);
        cs.addView(customisePage);
        customiseLayer.addView(cs, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        customiseLayer.setVisibility(View.GONE);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(outer);
        root.addView(customiseLayer);
        setContentView(root);
        if (state != null && state.getBoolean("customise", false)) showCustomise(true);
        touchSlop = android.view.ViewConfiguration.get(this).getScaledTouchSlop();

        showTab(state != null ? state.getInt("tab", 0) : 0, false);
    }

    // ---------------- Export / import custom presets ----------------

    private static final int REQ_EXPORT = 41, REQ_IMPORT = 42;

    private void startExport() {
        if (Prefs.customSignature(this).isEmpty()) {
            Toast.makeText(this, "No custom presets to export yet", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "WarmFrame-presets.json");
        try {
            startActivityForResult(i, REQ_EXPORT);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Couldn't open the file picker", Toast.LENGTH_SHORT).show();
        }
    }

    private void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        try {
            startActivityForResult(i, REQ_IMPORT);
        } catch (RuntimeException e) {
            Toast.makeText(this, "Couldn't open the file picker", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT) exportTo(uri);
        else if (requestCode == REQ_IMPORT) importFrom(uri);
    }

    private void exportTo(Uri uri) {
        try {
            org.json.JSONArray list = new org.json.JSONArray();
            for (int slot = 1; slot <= Prefs.MAX_CUSTOM; slot++) {
                if (!Prefs.customIsSet(this, slot)) continue;
                org.json.JSONObject o = new org.json.JSONObject();
                o.put("name", Prefs.customName(this, slot));
                o.put("temperature", Prefs.customTemp(this, slot));
                o.put("intensity", Prefs.customIntensity(this, slot));
                o.put("dim", Prefs.customDim(this, slot));
                list.put(o);
            }
            org.json.JSONObject root = new org.json.JSONObject();
            root.put("app", "WarmFrame");
            root.put("version", 1);
            root.put("presets", list);
            try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                out.write(root.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
            Toast.makeText(this, "Exported " + list.length() + " preset" + (list.length() == 1 ? "" : "s") + " \u2713",
                    Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Export failed", Toast.LENGTH_SHORT).show();
        }
    }

    private void importFrom(Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0 && sb.length() < 200_000) {
                    sb.append(new String(buf, 0, n, java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            org.json.JSONArray list = new org.json.JSONObject(sb.toString()).getJSONArray("presets");
            int added = 0, skipped = 0;
            for (int i = 0; i < list.length(); i++) {
                org.json.JSONObject o = list.getJSONObject(i);
                String name = o.optString("name", "").trim();
                int t = Prefs.clamp(o.getInt("temperature"), Prefs.TEMP_RED, Prefs.TEMP_MAX);
                int in = Prefs.clamp(o.getInt("intensity"), 0, 100);
                int d = Prefs.clamp(o.getInt("dim"), 0, 100);
                if (hasCustom(name, t, in, d)) { skipped++; continue; } // already there
                int slot = Prefs.nextFreeCustomSlot(this);
                if (slot == -1) { skipped += list.length() - i; break; }
                if (name.isEmpty()) name = "Custom " + slot;
                if (name.length() > 14) name = name.substring(0, 14);
                Prefs.saveCustom(this, slot, name, t, in, d);
                added++;
            }
            String msg = "Imported " + added + " preset" + (added == 1 ? "" : "s") + " \u2713";
            if (skipped > 0) msg += " (" + skipped + " skipped: already there or no space)";
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "That isn't a WarmFrame presets file", Toast.LENGTH_SHORT).show();
        }
    }

    private boolean hasCustom(String name, int t, int in, int d) {
        for (int slot = 1; slot <= Prefs.MAX_CUSTOM; slot++) {
            if (Prefs.customIsSet(this, slot) && Prefs.customName(this, slot).equals(name)
                    && Prefs.customTemp(this, slot) == t && Prefs.customIntensity(this, slot) == in
                    && Prefs.customDim(this, slot) == d) return true;
        }
        return false;
    }

    /** Shown instead of the normal screen after a crash, so the error can be copied and sent. */
    private void showCrashReport(String crash) {
        crashMode = true;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundColor(0xFF0D0D12);
        box.setPadding(dp(18), dp(48), dp(18), dp(18));
        TextView title = new TextView(this);
        title.setText("WarmFrame crashed last time");
        title.setTextSize(20);
        title.setTextColor(0xFFFFFFFF);
        box.addView(title);
        TextView hint = new TextView(this);
        hint.setText("Tap Copy and paste this into your chat so it can be fixed.");
        hint.setTextColor(0xFF9A9AA8);
        hint.setPadding(0, dp(6), 0, dp(10));
        box.addView(hint);
        LinearLayout buttons = new LinearLayout(this);
        box.addView(buttons);
        android.widget.Button copy = new android.widget.Button(this);
        copy.setText("Copy");
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
            if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("WarmFrame crash", crash));
            Toast.makeText(this, "Copied \u2713", Toast.LENGTH_SHORT).show();
        });
        buttons.addView(copy);
        android.widget.Button cont = new android.widget.Button(this);
        cont.setText("Continue");
        cont.setOnClickListener(v -> {
            Prefs.get(this).edit().remove("last_crash").commit();
            recreate();
        });
        buttons.addView(cont);
        TextView trace = new TextView(this);
        trace.setText(crash);
        trace.setTextIsSelectable(true);
        trace.setTextSize(11);
        trace.setTextColor(0xFFDDDDDD);
        ScrollView sv = new ScrollView(this);
        sv.addView(trace);
        box.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(box);
    }

    private boolean crashMode;

    // =====================================================================
    // Colour tab
    // =====================================================================

    private void buildColourPage(LinearLayout root) {
        LinearLayout sliders = card(root);
        LinearLayout adjHead = hbox();
        adjHead.setGravity(Gravity.CENTER_VERTICAL);
        sliders.addView(adjHead);
        adjHead.addView(heading("ADJUST"));
        adjHead.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        lockBtn = pill("", SURFACE_2, 14, false);
        lockBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
        lockBtn.setOnClickListener(v -> Prefs.setLocked(this, !Prefs.locked(this)));
        adjHead.addView(lockBtn);
        tempValue = sliderRow(sliders, "Colour temperature");
        tempBar = slider(sliders, TEMP_STEPS, p -> Prefs.setTemperature(this, Prefs.TEMP_MAX - p * 100));
        intensityValue = sliderRow(sliders, "Colour intensity");
        intensityBar = slider(sliders, 100, p -> Prefs.setIntensity(this, p));
        dimValue = sliderRow(sliders, "Screen dim");
        // Tap a value to type an exact number.
        tempValue.setOnClickListener(v -> askNumber("Colour temperature", "Kelvin, " + Prefs.TEMP_MIN + "\u2013" + Prefs.TEMP_MAX,
                Prefs.temperature(this), Prefs.TEMP_MIN, Prefs.TEMP_MAX, k -> Prefs.setTemperature(this, k)));
        intensityValue.setOnClickListener(v -> askNumber("Colour intensity", "Percent, 0\u2013100",
                Prefs.intensity(this), 0, 100, n -> Prefs.setIntensity(this, n)));
        dimValue.setOnClickListener(v -> askNumber("Screen dim", "Percent, 0\u2013100",
                Prefs.dim(this), 0, 100, n -> Prefs.setDim(this, n)));
        dimBar = slider(sliders, 100, p -> Prefs.setDim(this, p));
        blueLabel = text("", 15, ACCENT_LIGHT, true);
        blueLabel.setPadding(0, dp(10), 0, 0);
        sliders.addView(blueLabel);

        LinearLayout presets = card(root);
        LinearLayout head = hbox();
        head.setGravity(Gravity.CENTER_VERTICAL);
        presets.addView(head);
        head.addView(heading("PRESETS"));
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        saveBtn = pill("Save", SURFACE_2, 14, true);
        saveBtn.setPadding(dp(16), dp(6), dp(16), dp(6));
        saveBtn.setOnClickListener(v -> quickSave());
        head.addView(saveBtn);
        TextView add = pill("\uFF0B", SURFACE_2, 18, true);
        addBtn = add;
        add.setPadding(dp(16), dp(4), dp(16), dp(4));
        add.setOnClickListener(v -> addCustomPreset());
        LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        alp2.setMargins(dp(8), 0, 0, 0);
        head.addView(add, alp2);
        editBtn = pill("Edit", SURFACE_2, 14, false);
        editBtn.setPadding(dp(14), dp(6), dp(14), dp(6));
        editBtn.setOnClickListener(v -> setEditMode(!editMode));
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        elp.setMargins(dp(8), 0, 0, 0);
        head.addView(editBtn, elp);
        presetBox = vbox();
        // Shown only in Edit mode: choose 2 or 3 presets per row, right where you see the result.
        colRow = hbox();
        colRow.setGravity(Gravity.CENTER_VERTICAL);
        presets.addView(colRow, margins(0, dp(10), 0, 0));
        colRow.addView(text("Per row", 14, MUTED, false),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        for (int i = 0; i < 2; i++) {
            final int cols = i + 2;
            colBtns[i] = pill(String.valueOf(cols), SURFACE_2, 14, false);
            colBtns[i].setPadding(dp(20), dp(6), dp(20), dp(6));
            colBtns[i].setOnClickListener(v -> Prefs.setPresetColumns(this, cols));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.setMargins(dp(8), 0, 0, 0);
            colRow.addView(colBtns[i], clp);
        }
        colRow.setVisibility(View.GONE);
        presets.addView(presetBox, margins(0, dp(8), 0, 0));
        rebuildPresets();
    }

    private TextView sliderRow(LinearLayout parent, String name) {
        LinearLayout r = hbox();
        r.setPadding(0, dp(12), 0, 0);
        parent.addView(r);
        r.addView(text(name, 15, MUTED, false),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView value = text("", 15, TEXT, true);
        r.addView(value);
        return value;
    }

    // ---------------- Presets ----------------

    private void rebuildPresets() {
        presetSig = presetSignature();
        int cols = Prefs.presetColumns(this);
        presetBox.removeAllViews();
        presetChips.clear();
        presetChipValues.clear();
        presetChipSlots.clear();
        presetChipKeys.clear();
        for (String key : orderedKeys()) { // your chosen order (Edit \u2192 drag)
            if (key.startsWith("b:")) {
                String name = key.substring(2);
                int idx = java.util.Arrays.asList(PRESET_NAMES).indexOf(name);
                addChip(builtInChip(name, PRESET_VALUES[idx]), PRESET_VALUES[idx], 0);
            } else {
                int slot = Integer.parseInt(key.substring(2));
                int[] v = {Prefs.customTemp(this, slot), Prefs.customIntensity(this, slot), Prefs.customDim(this, slot)};
                addChip(customChip(slot, v), v, slot);
            }
            presetChipKeys.add(key);
        }
        if (editMode) {
            for (int i = 0; i < presetChips.size(); i++) makeDraggable(presetChips.get(i), presetChipKeys.get(i));
        }
        // lay out 2 or 3 per row (Settings \u2192 Preset layout)
        LinearLayout row = null;
        for (int i = 0; i < presetChips.size(); i++) {
            if (cols == 3) {
                presetChips.get(i).setTextSize(13);
                presetChips.get(i).setPadding(dp(6), dp(12), dp(6), dp(12));
            }
            if (i % cols == 0) {
                row = hbox();
                presetBox.addView(row);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            row.addView(presetChips.get(i), lp);
        }
        int leftover = presetChips.size() % cols;
        for (int k = 0; leftover > 0 && k < cols - leftover; k++) { // keep the last row's buttons the same width
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            row.addView(new View(this), lp);
        }
        if (presetChips.isEmpty()) {
            presetBox.addView(text("No presets. Tap \uFF0B to save one, or restore them in Settings \u2192 More options.",
                    14, MUTED, false));
        }
    }

    private void addChip(TextView chip, int[] values, int slot) {
        presetChips.add(chip);
        presetChipValues.add(values);
        presetChipSlots.add(slot);
    }

    private TextView builtInChip(String name, int[] v) {
        TextView b = pill(name, SURFACE_2, 15, false);
        b.setOnClickListener(x -> {
            if (Prefs.isOn(this) && selectedName() != null && selectedName().equals(name)) {
                turnOff(); // tapping the selected preset again switches the filter off
                return;
            }
            Prefs.setActiveCustom(this, 0);
            applyValues(v[0], v[1], v[2]);
        });
        b.setOnLongClickListener(x -> {
            new AlertDialog.Builder(this)
                    .setTitle("Remove \u201c" + name + "\u201d?")
                    .setMessage("Bring it back any time in Settings \u2192 More options.")
                    .setPositiveButton("Remove", (d, w) -> Prefs.setPresetHidden(this, name, true))
                    .setNegativeButton("Cancel", null)
                    .show();
            return true;
        });
        return b;
    }

    private TextView customChip(int slot, int[] v) {
        TextView b = pill(Prefs.customName(this, slot), SURFACE_2, 15, false);
        b.setOnClickListener(x -> {
            if (Prefs.isOn(this) && activeSlot() == slot) {
                turnOff(); // tapping the selected preset again switches the filter off
                return;
            }
            Prefs.setActiveCustom(this, slot);
            applyValues(v[0], v[1], v[2]);
        });
        b.setOnLongClickListener(x -> {
            customMenu(slot);
            return true;
        });
        return b;
    }

    /** Number box with the numeric keypad open; the slider follows the typed value. */
    private void askNumber(String title, String hint, int current, int min, int max, IntConsumer onSet) {
        if (Prefs.locked(this)) {
            Toast.makeText(this, "Unlock first (tap Locked above)", Toast.LENGTH_SHORT).show();
            return;
        }
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setSingleLine(true);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(4)});
        input.setText(String.valueOf(current));
        input.setSelectAllOnFocus(true);
        input.setHint(hint);
        LinearLayout box = vbox();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        TextView note = text(hint, 13, MUTED, false);
        note.setPadding(dp(4), dp(4), 0, 0);
        box.addView(note);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Set", null)
                .setNegativeButton("Cancel", null)
                .create();
        Runnable apply = () -> {
            String t = input.getText().toString().trim();
            if (t.isEmpty()) return;
            int n;
            try {
                n = Integer.parseInt(t);
            } catch (NumberFormatException e) {
                return;
            }
            onSet.accept(Math.max(min, Math.min(max, n))); // out-of-range values are clamped
            dialog.dismiss();
        };
        input.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                apply.run();
                return true;
            }
            return false;
        });
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> apply.run());
        input.requestFocus();
        input.selectAll();
        input.postDelayed(() -> {
            android.view.inputmethod.InputMethodManager imm =
                    getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (imm != null) imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        }, 150);
    }

    // ---------------- Rearranging presets (Edit mode) ----------------

    /** Visible presets (built-in not removed, plus custom ones) in your chosen order. */
    private List<String> orderedKeys() {
        List<String> keys = new ArrayList<>();
        for (String n : PRESET_NAMES) if (!Prefs.presetHidden(this, n)) keys.add("b:" + n);
        for (int slot = 1; slot <= Prefs.MAX_CUSTOM; slot++) if (Prefs.customIsSet(this, slot)) keys.add("c:" + slot);
        return Prefs.ordered(this, keys);
    }

    private String presetSignature() {
        return Prefs.hiddenSignature(this) + "|" + Prefs.customSignature(this) + "|"
                + Prefs.presetColumns(this) + "|" + Prefs.presetOrder(this) + "|" + editMode;
    }

    private void setEditMode(boolean on) {
        editMode = on;
        editBtn.setText(on ? "Done" : "Edit");
        stylePill(editBtn, on ? ACCENT : SURFACE_2, false);
        saveBtn.setVisibility(on ? View.GONE : View.VISIBLE);
        addBtn.setVisibility(on ? View.GONE : View.VISIBLE);
        colRow.setVisibility(on ? View.VISIBLE : View.GONE);
        if (on) Toast.makeText(this, "Drag presets to move them, or choose how many per row", Toast.LENGTH_SHORT).show();
        rebuildPresets();
        refreshPresetHighlight();
    }

    private void styleDashed(TextView chip, boolean target) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(SURFACE_2);
        shape.setCornerRadius(dp(14));
        shape.setStroke(dp(2), target ? ACCENT : MUTED, dp(6), dp(4));
        chip.setBackground(shape);
    }

    /** In Edit mode: long-press to pick a preset up, drop it on another to move it there. */
    private void makeDraggable(TextView chip, String key) {
        chip.setOnClickListener(v -> Toast.makeText(this, "Long-press and drag to move", Toast.LENGTH_SHORT).show());
        chip.setOnLongClickListener(v -> {
            v.startDragAndDrop(android.content.ClipData.newPlainText("preset", key),
                    new View.DragShadowBuilder(v), key, 0);
            v.setAlpha(0.3f);
            return true;
        });
        chip.setOnDragListener((v, e) -> {
            switch (e.getAction()) {
                case android.view.DragEvent.ACTION_DRAG_STARTED:
                    return true;
                case android.view.DragEvent.ACTION_DRAG_ENTERED:
                    styleDashed(chip, true);
                    return true;
                case android.view.DragEvent.ACTION_DRAG_EXITED:
                    styleDashed(chip, false);
                    return true;
                case android.view.DragEvent.ACTION_DROP: {
                    Object from = e.getLocalState();
                    if (from instanceof String && !from.equals(key)) {
                        List<String> keys = orderedKeys();
                        int to = keys.indexOf(key);
                        keys.remove(from);
                        keys.add(to, (String) from); // take the dropped spot; others shift along
                        String order = android.text.TextUtils.join(",", keys);
                        presetBox.post(() -> Prefs.setPresetOrder(this, order)); // after the drag has finished
                    }
                    return true;
                }
                case android.view.DragEvent.ACTION_DRAG_ENDED:
                    v.setAlpha(1f);
                    styleDashed(chip, false);
                    return true;
            }
            return false;
        });
    }

    /** Highlights whichever preset matches the current settings. */
    /**
     * Highlights the selected preset: the selected custom preset if there is one (even when it has
     * the same settings as a built-in), otherwise the built-in preset matching the current settings.
     */
    private void refreshPresetHighlight() {
        if (editMode) {
            for (TextView chip : presetChips) styleDashed(chip, false);
            return;
        }
        int t = Prefs.temperature(this), in = Prefs.intensity(this), d = Prefs.dim(this);
        int activeSlot = Prefs.activeCustom(this);
        if (activeSlot > 0 && !Prefs.customIsSet(this, activeSlot)) activeSlot = 0;
        boolean on = Prefs.isOn(this); // nothing is highlighted while the filter is off
        boolean builtInMatched = false;
        for (int i = 0; i < presetChips.size(); i++) {
            int slot = presetChipSlots.get(i);
            int[] v = presetChipValues.get(i);
            boolean active;
            if (activeSlot > 0) {
                active = slot == activeSlot;
            } else {
                active = slot == 0 && !builtInMatched && v[0] == t && v[1] == in && v[2] == d;
                if (active) builtInMatched = true;
            }
            stylePill(presetChips.get(i), SURFACE_2, active && on);
            presetChips.get(i).setSelected(active && on); // screen readers announce "selected"
        }
    }

    /** ＋ : asks what to start from (current settings or a built-in preset), then creates the preset. */
    private void addCustomPreset() {
        if (blockedByLock()) return;
        int slot = Prefs.nextFreeCustomSlot(this);
        if (slot == -1) {
            Toast.makeText(this, "Up to " + Prefs.MAX_CUSTOM + " custom presets", Toast.LENGTH_SHORT).show();
            return;
        }
        String selected = selectedName();
        if (selected != null) { // already picked one: start from it, no question
            String name = "Custom " + slot;
            Prefs.saveCustom(this, slot, name, Prefs.temperature(this), Prefs.intensity(this), Prefs.dim(this));
            Prefs.setActiveCustom(this, slot);
            Toast.makeText(this, name + " created from " + selected + ". Adjust, then tap Save.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        List<String> labels = new ArrayList<>();
        List<int[]> starts = new ArrayList<>();
        labels.add("Current settings");
        starts.add(null);
        for (int i = 0; i < PRESET_NAMES.length; i++) {
            labels.add(PRESET_NAMES[i]);
            starts.add(PRESET_VALUES[i]);
        }
        new AlertDialog.Builder(this)
                .setTitle("New preset \u2014 start from\u2026")
                .setItems(labels.toArray(new String[0]), (dlg, which) -> {
                    int[] v = starts.get(which);
                    if (v != null) Prefs.setAll(this, v[0], v[1], v[2]); // load the chosen preset first
                    String name = "Custom " + slot;
                    Prefs.saveCustom(this, slot, name, Prefs.temperature(this), Prefs.intensity(this), Prefs.dim(this));
                    Prefs.setActiveCustom(this, slot);
                    Toast.makeText(this, name + " created. Adjust the sliders, then tap Save.", Toast.LENGTH_LONG).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** The selected custom slot, or 0. */
    private int activeSlot() {
        int s = Prefs.activeCustom(this);
        return s > 0 && Prefs.customIsSet(this, s) ? s : 0;
    }

    /** Name of the highlighted preset (selected custom, or built-in matching the settings), or null. */
    private String selectedName() {
        if (!Prefs.isOn(this)) return null; // deselected: nothing highlighted
        int slot = activeSlot();
        if (slot > 0) return Prefs.customName(this, slot);
        int t = Prefs.temperature(this), in = Prefs.intensity(this), d = Prefs.dim(this);
        for (int i = 0; i < PRESET_NAMES.length; i++) {
            if (Prefs.presetHidden(this, PRESET_NAMES[i])) continue;
            int[] v = PRESET_VALUES[i];
            if (v[0] == t && v[1] == in && v[2] == d) return PRESET_NAMES[i];
        }
        return null;
    }

    private void turnOff() {
        Snooze.clear(this);
        Prefs.setOn(this, false);
        refreshUi(); // update the screen straight away (don't rely only on the settings listener)
    }

    /** Save with no custom preset selected: make a new one from the current settings. */
    private void saveAsNew() {
        int slot = Prefs.nextFreeCustomSlot(this);
        if (slot == -1) {
            Toast.makeText(this, "Up to " + Prefs.MAX_CUSTOM + " custom presets", Toast.LENGTH_SHORT).show();
            return;
        }
        saveToSlot(slot, "Custom " + slot);
    }

    /** Save: updates the custom preset you last tapped, or makes a new one if there isn't one. */
    private void quickSave() {
        if (blockedByLock()) return;
        int slot = Prefs.activeCustom(this);
        if (slot > 0 && Prefs.customIsSet(this, slot)) {
            saveToSlot(slot, Prefs.customName(this, slot));
        } else {
            saveAsNew();
        }
    }

    private boolean blockedByLock() {
        if (!Prefs.locked(this)) return false;
        Toast.makeText(this, "Unlock first (tap Locked above)", Toast.LENGTH_SHORT).show();
        return true;
    }

    /** Saves the current settings into a custom slot and selects it. No duplicate check: always saves. */
    private void saveToSlot(int slot, String name) {
        Prefs.saveCustom(this, slot, name, Prefs.temperature(this), Prefs.intensity(this), Prefs.dim(this));
        Prefs.setActiveCustom(this, slot); // select it, so Save and the highlight follow the new preset
        Toast.makeText(this, "Saved to " + name + " \u2713", Toast.LENGTH_SHORT).show();
    }

    private void customMenu(int slot) {
        String[] options = {"Rename", "Delete"};
        new AlertDialog.Builder(this)
                .setTitle(Prefs.customName(this, slot))
                .setItems(options, (dlg, which) -> {
                    if (which == 0) renamePreset(slot);
                    else deleteCustom(slot);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Fully removes a custom preset (storage + list) and frees its number and name for reuse. */
    private void deleteCustom(int slot) {
        boolean wasActive = Prefs.activeCustom(this) == slot;
        Prefs.removeFromOrder(this, "c:" + slot);
        Prefs.clearCustom(this, slot);
        if (wasActive) {
            Prefs.setActiveCustom(this, 0);
            int[] night = PRESET_VALUES[1]; // switch to Night
            Prefs.setAll(this, night[0], night[1], night[2]);
        }
        rebuildPresets();
        refreshPresetHighlight();
    }

    private void renamePreset(int slot) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(14)});
        input.setText(Prefs.customName(this, slot));
        input.setSelectAllOnFocus(true);
        LinearLayout box = vbox();
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(input);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Rename preset")
                .setView(box)
                .setPositiveButton("Save", (dlg, w) -> {
                    String name = input.getText().toString().trim();
                    Prefs.setCustomName(this, slot, name.isEmpty() ? "Custom " + slot : name);
                })
                .setNegativeButton("Cancel", null)
                .create();
        // Open the keyboard straight away, with the name selected ready to type over.
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog.show();
        input.requestFocus();
        input.selectAll();
        input.postDelayed(() -> {
            android.view.inputmethod.InputMethodManager imm =
                    getSystemService(android.view.inputmethod.InputMethodManager.class);
            if (imm != null) imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        }, 150);
    }

    private void applyValues(int temp, int intensity, int dim) {
        Prefs.setAll(this, temp, intensity, dim);
        Snooze.clear(this);
        if (FilterService.canFilter(this)) {
            Prefs.setOn(this, true);
            FilterService.start(this, null);
            refreshUi();
        } else {
            turnOnAfterGrant = true;
            openOverlaySettings();
        }
    }

    // =====================================================================
    // Customise page, opened from the cog (Accent colour here; Feel and App icon are added in buildSettingsPage)
    // =====================================================================

    private void buildAccentCard(LinearLayout root) {
        LinearLayout c = card(root);
        c.addView(heading("ACCENT COLOUR"));
        LinearLayout r1 = hbox(), r2 = hbox();
        c.addView(r1, margins(0, dp(10), 0, 0));
        c.addView(r2, margins(0, dp(10), 0, 0));
        boolean wallpaperAvailable = Build.VERSION.SDK_INT >= 31;
        int saved = Prefs.accent(this);
        int total = ACCENTS.length + (wallpaperAvailable ? 1 : 0);
        for (int n = 0; n < total; n++) {
            boolean isWallpaper = wallpaperAvailable && n == 0;
            int i = wallpaperAvailable ? n - 1 : n;
            final int value = isWallpaper ? Prefs.ACCENT_WALLPAPER : ACCENTS[i];
            final int colour = isWallpaper ? getColor(android.R.color.system_accent1_400) : ACCENTS[i];
            boolean selected = saved == value;
            LinearLayout cell = vbox();
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            View dot = new View(this);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(colour);
            if (selected) d.setStroke(dp(3), TEXT); // current choice
            dot.setBackground(d);
            cell.addView(dot, new LinearLayout.LayoutParams(dp(36), dp(36)));
            TextView name = text(isWallpaper ? "Wallpaper" : ACCENT_NAMES[i], 12, selected ? TEXT : MUTED, selected);
            name.setGravity(Gravity.CENTER);
            name.setPadding(0, dp(4), 0, 0);
            cell.addView(name);
            cell.setContentDescription((isWallpaper ? "Wallpaper" : ACCENT_NAMES[i]) + " accent colour" + (selected ? ", selected" : ""));
            cell.setOnClickListener(v -> {
                if (selected) return;
                Prefs.setAccent(this, value);
                recreate(); // redraw the whole app in the new colour
            });
            int perRow = (total + 1) / 2;
            (n < perRow ? r1 : r2).addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }

        // Background: dark (default) or pure black for AMOLED screens
        LinearLayout bg = card(root);
        bg.addView(heading("BACKGROUND"));
        Switch black = settingSwitch(bg, "Pure black (AMOLED)");
        black.setChecked(Prefs.pureBlack(this));
        bg.addView(text("Black pixels switch off on AMOLED screens, saving a little battery.", 13, MUTED, false));
        black.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setPureBlack(this, checked);
            recreate(); // redraw the whole app with the new background
        });
    }

    // ---------------- Pause in chosen apps ----------------

    private void openUsageAccess() {
        chooseAppsAfterAccess = true;
        Toast.makeText(this, "Find WarmFrame and allow Usage Access", Toast.LENGTH_LONG).show();
        try {
            startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            try {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } catch (RuntimeException ignored) {
            }
        }
    }

    /** Lists your apps (loaded in the background) and lets you tick the ones to pause in. */
    private void chooseApps() {
        Toast.makeText(this, "Loading your apps\u2026", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            java.util.TreeMap<String, String> apps = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            for (android.content.pm.ResolveInfo r : pm.queryIntentActivities(launcher, 0)) {
                String pkg = r.activityInfo.packageName;
                if (pkg.equals(getPackageName())) continue;
                apps.put(r.loadLabel(pm).toString() + "\u0000" + pkg, pkg);
            }
            runOnUiThread(() -> showAppPicker(apps));
        }).start();
    }

    private void showAppPicker(java.util.TreeMap<String, String> apps) {
        if (isFinishing()) return;
        String[] labels = new String[apps.size()];
        String[] pkgs = new String[apps.size()];
        boolean[] checked = new boolean[apps.size()];
        java.util.Set<String> current = Prefs.pausedPackages(this);
        int i = 0;
        for (java.util.Map.Entry<String, String> e : apps.entrySet()) {
            labels[i] = e.getKey().substring(0, e.getKey().indexOf('\u0000'));
            pkgs[i] = e.getValue();
            checked[i] = current.contains(pkgs[i]);
            i++;
        }
        new AlertDialog.Builder(this)
                .setTitle("Pause the filter in\u2026")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Save", (d, w) -> {
                    java.util.Set<String> chosen = new java.util.HashSet<>();
                    for (int k = 0; k < pkgs.length; k++) if (checked[k]) chosen.add(pkgs[k]);
                    Prefs.setPausedPackages(this, chosen);
                    Toast.makeText(this, chosen.size() + " app" + (chosen.size() == 1 ? "" : "s") + " chosen \u2713",
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    /** Picks the app's colours: wallpaper-matched (Material You) or the chosen accent. */
    private void applyPalette() {
        int chosen = Prefs.accent(this);
        if (chosen == Prefs.ACCENT_WALLPAPER && Build.VERSION.SDK_INT >= 31) {
            ACCENT = getColor(android.R.color.system_accent1_400);
            ACCENT_LIGHT = getColor(android.R.color.system_accent1_200);
            BG = getColor(android.R.color.system_neutral1_900);
            TEXT = getColor(android.R.color.system_neutral1_50);
            MUTED = getColor(android.R.color.system_neutral2_300);
            SURFACE = mix(BG, ACCENT, 0.10f);
            SURFACE_2 = mix(BG, ACCENT, 0.20f);
        } else {
            ACCENT = chosen;
            ACCENT_LIGHT = lighten(chosen);
            SURFACE = mix(0xFF17171F, ACCENT, 0.06f);
            SURFACE_2 = mix(0xFF24242E, ACCENT, 0.10f);
        }
        if (Prefs.pureBlack(this)) {
            // True black: AMOLED pixels switch off. Cards stay just visible against it.
            BG = 0xFF000000;
            SURFACE = mix(0xFF0E0E10, ACCENT, 0.06f);
            SURFACE_2 = mix(0xFF1B1B20, ACCENT, 0.10f);
        }
    }

    /** Blends colour b into a by the given amount (0-1). */
    private static int mix(int a, int b, float t) {
        int r = Math.round(((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int g = Math.round(((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int bl = Math.round((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** A lighter version of a colour, for text on the dark background. */
    private static int lighten(int c) {
        int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
        r += (255 - r) * 35 / 100;
        g += (255 - g) * 35 / 100;
        b += (255 - b) * 35 / 100;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    // =====================================================================
    // Settings tab
    // =====================================================================

    private void buildSettingsPage(LinearLayout root) {
        // Schedule
        LinearLayout sched = card(root);
        sched.addView(heading("SCHEDULE"));
        // Three options side by side; the chosen one's settings appear underneath.
        LinearLayout modeRow = hbox();
        sched.addView(modeRow, margins(0, dp(8), 0, 0));
        String[] modeNames = {"Off", "Sunset", "Fixed"};
        int[] modes = {Schedule.MODE_OFF, Schedule.MODE_SUN, Schedule.MODE_FIXED};
        for (int i = 0; i < 3; i++) {
            final int mode = modes[i];
            schedBtns[i] = pill(modeNames[i], SURFACE_2, 13, false);
            schedBtns[i].setPadding(dp(6), dp(10), dp(6), dp(10));
            schedBtns[i].setSingleLine(true);
            schedBtns[i].setAutoSizeTextTypeUniformWithConfiguration(10, 13, 1,
                    android.util.TypedValue.COMPLEX_UNIT_SP); // shrink slightly if needed to stay on one line
            schedBtns[i].setOnClickListener(v -> {
                Prefs.setScheduleMode(this, mode);
                Schedule.update(this, true);
                if (mode == Schedule.MODE_SUN && !Prefs.hasLocation(this)) placeInput.requestFocus();
                else hideKeyboard();
            });
            modeRow.addView(schedBtns[i], weighted(dp(3)));
        }

        fixedRow = hbox();
        sched.addView(fixedRow, margins(0, dp(6), 0, 0));
        fixedOnBtn = pill("", SURFACE_2, 15, false);
        fixedOnBtn.setOnClickListener(v -> pickTime(true));
        fixedRow.addView(fixedOnBtn, weighted(dp(3)));
        fixedOffBtn = pill("", SURFACE_2, 15, false);
        fixedOffBtn.setOnClickListener(v -> pickTime(false));
        fixedRow.addView(fixedOffBtn, weighted(dp(3)));

        sunRow = hbox();
        sunRow.setGravity(Gravity.CENTER_VERTICAL);
        sched.addView(sunRow, margins(0, dp(6), 0, 0));
        placeInput = new EditText(this);
        placeInput.setHint("Postcode or town");
        placeInput.setTextColor(TEXT);
        placeInput.setHintTextColor(MUTED);
        placeInput.setSingleLine(true);
        placeInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        placeInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        sunRow.addView(placeInput, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView setPlace = pill("Set", ACCENT, 15, true);
        setPlace.setPadding(dp(20), dp(10), dp(20), dp(10));
        setPlace.setOnClickListener(v -> lookUpPlace());
        sunRow.addView(setPlace);
        placeInput.setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                lookUpPlace();
                return true;
            }
            return false;
        });

        scheduleStatus = text("", 14, MUTED, false);
        scheduleStatus.setPadding(0, dp(8), 0, 0);
        sched.addView(scheduleStatus);
        exactAlarmBtn = pill("Allow exact timing", SURFACE_2, 14, false);
        exactAlarmBtn.setOnClickListener(v -> askExactAlarms());
        sched.addView(exactAlarmBtn, margins(0, dp(8), 0, 0));


        // Pause in chosen apps (off by default; Usage Access only requested when switched on)
        LinearLayout pause = card(root);
        pauseSwitch = settingSwitch(pause, "Pause in chosen apps");
        pause.addView(text("For photos, videos or games. WarmFrame will ask permission to see which app is open.", 13, MUTED, false));
        pauseAccessBtn = pill("Allow Usage Access", ACCENT, 15, true);
        pauseAccessBtn.setOnClickListener(v -> openUsageAccess());
        pause.addView(pauseAccessBtn, margins(0, dp(10), 0, 0));
        pauseChooseBtn = pill("Choose apps", SURFACE_2, 15, false);
        pauseChooseBtn.setOnClickListener(v -> chooseApps());
        pause.addView(pauseChooseBtn, margins(0, dp(8), 0, 0));
        pauseSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (updatingUi) return;
            Prefs.setPauseApps(this, checked);
            if (!checked) return;
            if (!FilterService.hasUsageAccess(this)) openUsageAccess();
            else if (Prefs.pausedPackages(this).isEmpty()) chooseApps();
        });

        // Notification
        LinearLayout notif = card(root);
        keepNotifSwitch = new Switch(this);
        tintSwitch(keepNotifSwitch);
        keepNotifSwitch.setText("Keep controls in notifications");
        keepNotifSwitch.setTextColor(TEXT);
        keepNotifSwitch.setTextSize(15);
        keepNotifSwitch.setPadding(0, dp(8), 0, dp(4));
        notif.addView(keepNotifSwitch);
        keepNotifHint = text("", 13, MUTED, false);
        notif.addView(keepNotifHint);
        keepNotifSwitch.setOnCheckedChangeListener((b, checked) -> {
            updateKeepNotifHint(checked);
            if (updatingUi) return;
            Prefs.setKeepNotification(this, checked); // a running service reacts to this
            if (checked) FilterService.start(this, null);
        });

        // Fade (how the filter turns on and off, so it lives in Settings)
        LinearLayout feel = card(root);
        fadesSwitch = settingSwitch(feel, "Smooth fade");
        feel.addView(text("The filter fades in and out gently instead of switching instantly.", 13, MUTED, false));
        fadesSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (!updatingUi) Prefs.setFades(this, checked);
        });

        // App icon (real app icons, like banking apps)
        LinearLayout icon = card(customisePage);
        icon.addView(heading("APP ICON"));
        LinearLayout iconRow = null;
        for (int i = 0; i < AppIcons.NAMES.length; i++) {
            if (i % 4 == 0) {
                iconRow = hbox();
                icon.addView(iconRow, margins(0, dp(6), 0, 0));
            }
            iconCells[i] = iconCell(iconRow, i);
        }
        TextView iconTip = text("To put it on your home screen: long-press WarmFrame in your app drawer and "
                + "drag it there.", 13, MUTED, false);
        iconTip.setPadding(0, dp(8), 0, 0);
        icon.addView(iconTip);

        // Missing permissions (only shown when something needs fixing)
        setupPermCard = card(root);
        setupPermCard.addView(heading("NEEDS ATTENTION"));
        overlayBtn = pill("Allow \u2018Display over other apps\u2019", SURFACE_2, 15, false);
        overlayBtn.setOnClickListener(v -> openOverlaySettings());
        setupPermCard.addView(overlayBtn, margins(0, dp(6), 0, 0));
        notifBtn = pill("Allow notifications", SURFACE_2, 15, false);
        notifBtn.setOnClickListener(v -> askNotifications());
        setupPermCard.addView(notifBtn, margins(0, dp(6), 0, 0));
        batteryBtn = pill("Stop Android closing WarmFrame", SURFACE_2, 15, false);
        batteryBtn.setOnClickListener(v -> askBattery());
        setupPermCard.addView(batteryBtn, margins(0, dp(6), 0, 0));

        // Advanced (collapsed)
        advancedToggle = pill("More options", BG, 15, false);
        setChevron(advancedToggle, false);
        advancedToggle.setContentDescription("More options, collapsed");
        root.addView(advancedToggle, margins(0, dp(14), 0, 0));
        advancedBox = vbox();
        advancedBox.setVisibility(View.GONE);
        root.addView(advancedBox);
        advancedToggle.setOnClickListener(v -> {
            boolean show = advancedBox.getVisibility() != View.VISIBLE;
            setChevron(advancedToggle, show);
            advancedToggle.setContentDescription("More options, " + (show ? "expanded" : "collapsed"));
            if (show) {
                advancedBox.setAlpha(0f);
                advancedBox.setTranslationY(-dp(12));
                advancedBox.setVisibility(View.VISIBLE);
                advancedBox.animate().alpha(1f).translationY(0).setDuration(220).start();
            } else {
                advancedBox.animate().alpha(0f).translationY(-dp(8)).setDuration(150)
                        .withEndAction(() -> advancedBox.setVisibility(View.GONE)).start();
            }
            if (show) { // scroll down so the opened section is in view
                pageScrolls[1].post(() -> pageScrolls[1].smoothScrollTo(0, advancedToggle.getTop() - dp(8)));
            }
        });

        LinearLayout a11y = card(advancedBox);
        a11y.addView(heading("ACCESSIBILITY MODE"));
        a11y.addView(text("Tints the status bar, notifications and lock screen too, and blocks up to ~95% "
                + "of blue light. WarmFrame never reads your screen and has no internet access.", 14, MUTED, false));
        a11yStatus = text("", 14, TEXT, true);
        a11yStatus.setPadding(0, dp(8), 0, dp(8));
        a11y.addView(a11yStatus);
        TextView a11yBtn = pill("Open Accessibility settings", SURFACE_2, 15, false);
        a11yBtn.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                if (!FilterAccessibilityService.isActive()) {
                    Toast.makeText(this, "Tap WarmFrame and switch it on", Toast.LENGTH_LONG).show();
                }
            } catch (RuntimeException ignored) {
            }
        });
        a11y.addView(a11yBtn);
        TextView restricted = text("Greyed out? Open App info \u2192 \u22EE \u2192 Allow restricted settings.",
                13, MUTED, false);
        restricted.setPadding(0, dp(8), 0, dp(6));
        a11y.addView(restricted);
        TextView appInfo = pill("Open App info", SURFACE_2, 15, false);
        appInfo.setOnClickListener(v -> startActivity(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));
        a11y.addView(appInfo);

        LinearLayout backup = card(advancedBox);
        backup.addView(heading("BACKUP"));
        TextView exportBtn = pill("Export custom presets", SURFACE_2, 15, false);
        exportBtn.setOnClickListener(v -> startExport());
        backup.addView(exportBtn, margins(0, dp(6), 0, 0));
        TextView importBtn = pill("Import custom presets", SURFACE_2, 15, false);
        importBtn.setOnClickListener(v -> startImport());
        backup.addView(importBtn, margins(0, dp(6), 0, 0));
        backup.addView(text("Saves your custom presets to a small file on your phone, e.g. in Downloads.",
                13, MUTED, false));

        LinearLayout restore = card(advancedBox);
        restore.addView(heading("PRESETS"));
        restoreBtn = pill("Restore removed presets", SURFACE_2, 15, false);
        restoreBtn.setOnClickListener(v -> {
            Prefs.restoreBuiltInPresets(this);
            Toast.makeText(this, "Presets restored \u2713", Toast.LENGTH_SHORT).show();
        });
        restore.addView(restoreBtn, margins(0, dp(6), 0, 0));
        restore.addView(text("Your custom presets aren't affected.", 13, MUTED, false));
    }

    // =====================================================================
    // Info tab
    // =====================================================================

    /** About and tips: a custom dark sheet grouped by section, from the info icon at the top right. */
    private void showAbout() {
        android.app.Dialog d = new android.app.Dialog(this);
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);

        LinearLayout sheet = vbox();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(mix(SURFACE, SURFACE_2, 0.5f));
        bg.setCornerRadius(dp(26));
        sheet.setBackground(bg);
        sheet.setPadding(dp(22), dp(20), dp(22), dp(18));

        LinearLayout top = hbox();
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("WarmFrame v" + versionName(), 20, TEXT, true);
        top.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        ImageView close = new ImageView(this);
        close.setImageResource(R.drawable.ic_close);
        close.setColorFilter(MUTED);
        close.setContentDescription("Close");
        close.setPadding(dp(4), dp(4), dp(4), dp(4));
        close.setOnClickListener(v -> d.dismiss());
        top.addView(close, new LinearLayout.LayoutParams(dp(32), dp(32)));
        sheet.addView(top);

        LinearLayout body = vbox();
        aboutSection(body, "ADJUST", new Object[][]{
                {R.drawable.ic_i_temp, "Colour temperature", " makes the screen warmer. At 1900K and below the tint has no blue."},
                {R.drawable.ic_i_tune, "Colour intensity", " sets how strong the tint is."},
                {R.drawable.ic_i_dim, "Screen dim", " darkens beyond your phone's lowest brightness. Lowering both helps most."},
                {R.drawable.ic_lock, "Locked", " stops the sliders moving by accident. Tap it to unlock."},
                {R.drawable.ic_i_edit, "Exact values:", " when unlocked, tap a number (e.g. 40%) to type it in."},
                {R.drawable.ic_i_shield, "Blue light blocked", " is capped at ~80% so taps still work. Accessibility mode (Settings \u2192 More options) goes to ~95%."},
        });
        aboutSection(body, "PRESETS", new Object[][]{
                {R.drawable.ic_i_touch, "Tap", " a preset to use it, and again to turn it off. Save updates your custom preset; + adds a new one."},
                {R.drawable.ic_i_move, "Edit", " to rearrange (long-press and drag) or choose 2 or 3 per row."},
                {R.drawable.ic_i_edit, "Long-press", " your own presets to rename or delete them, or a built-in one to hide it (restore in Settings \u2192 More options)."},
                {R.drawable.ic_moon, "Max block", " is pure red, the best choice for sleep. Night and Bedtime block ~80% of blue."},
        });
        aboutSection(body, "GOOD TO KNOW", new Object[][]{
                {R.drawable.ic_i_bell, "Notification:", " Off, Weaker and Stronger buttons. Tap it to open the app."},
                {R.drawable.ic_i_tiles, "Quick Settings tile:", " pull the shade down fully, tap the pencil, drag WarmFrame in."},
                {R.drawable.ic_palette, "Colours and app icon:", " tap the palette icon at the top."},
                {R.drawable.ic_i_hide, "\u201cDisplaying over other apps\u201d", " notice: long-press it and switch it off to hide it."},
                {R.drawable.ic_i_shield, "Private:", " no ads, no tracking and no internet access."},
        });
        TextView gh = pill("Get the latest version on GitHub", ACCENT, 15, true);
        gh.setTextColor(0xFFFFFFFF);
        gh.setOnClickListener(v -> openLatestRelease());
        body.addView(gh, margins(0, dp(20), 0, 0));
        TextView by = text("Made by Bilal Mirza", 13, MUTED, false);
        by.setGravity(Gravity.CENTER);
        body.addView(by, margins(0, dp(12), 0, 0));
        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.addView(body);
        sheet.addView(sv, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        d.setContentView(sheet);
        android.view.Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            w.setLayout((int) (dm.widthPixels * 0.92f), (int) (dm.heightPixels * 0.82f));
            w.setDimAmount(0.65f);
        }
        d.show();
    }

    /** One section of the About sheet: a small heading, then rows of accent icon + text. */
    private void aboutSection(LinearLayout box, String title, Object[][] items) {
        TextView h = heading(title);
        h.setPadding(0, dp(18), 0, dp(2));
        box.addView(h);
        for (Object[] it : items) {
            LinearLayout row = hbox();
            row.setPadding(0, dp(10), 0, 0);
            ImageView ic = new ImageView(this);
            ic.setImageResource((Integer) it[0]);
            ic.setColorFilter(ACCENT_LIGHT);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(19), dp(19));
            ilp.setMargins(0, dp(1), dp(12), 0);
            row.addView(ic, ilp);
            SpannableStringBuilder sb = new SpannableStringBuilder((String) it[1]);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(TEXT), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append((String) it[2]);
            TextView t = text("", 14, MUTED, false);
            t.setText(sb);
            t.setLineSpacing(0, 1.2f);
            row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            box.addView(row);
        }
    }

    /** Adds a right-pointing (closed) or down-pointing (open) arrow icon after a label. */
    private void setChevron(TextView t, boolean open) {
        android.graphics.drawable.Drawable d = getDrawable(open ? R.drawable.ic_expand_more : R.drawable.ic_chevron_right).mutate();
        d.setTint(TEXT);
        d.setBounds(0, 0, dp(20), dp(20));
        t.setCompoundDrawables(null, null, d, null);
        t.setCompoundDrawablePadding(dp(2));
    }

    static final String RELEASES_URL = "https://github.com/Bilal-M360/WarmFrame/releases/latest";

    /** Opens the GitHub release page in the browser (the app itself still has no internet access). */
    private void openLatestRelease() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_URL)));
        } catch (RuntimeException e) {
            Toast.makeText(this, "No browser found. Visit " + RELEASES_URL, Toast.LENGTH_LONG).show();
        }
    }

    /** Small circled "i" that opens an explanation. */
    private TextView infoIcon(Runnable onTap) {
        TextView t = text("i", 12, MUTED, true);
        t.setGravity(Gravity.CENTER);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setStroke(dp(1), MUTED);
        t.setBackground(ring);
        t.setOnClickListener(v -> onTap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(20), dp(20));
        lp.setMargins(dp(8), 0, 0, 0);
        t.setLayoutParams(lp);
        // bigger invisible touch area via padding-free wrapper isn't needed: 20dp + margin is tappable enough
        return t;
    }

    private void showInfo(String title, String[][] items) {
        showInfo(title, null, items);
    }

    /** Pop-up explanation; an optional note sits at the top in a distinct italic style. */
    private void showInfo(String title, String note, String[][] items) {
        showInfo(title, note, items, null, null);
    }

    private void showInfo(String title, String note, String[][] items, String buttonLabel, Runnable buttonAction) {
        LinearLayout box = vbox();
        box.setPadding(dp(22), dp(8), dp(22), 0);
        if (note != null) {
            TextView n = text(note, 14, ACCENT_LIGHT, false);
            n.setTypeface(Typeface.defaultFromStyle(Typeface.ITALIC));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor((ACCENT & 0x00FFFFFF) | 0x1A000000);
            bg.setCornerRadius(dp(10));
            n.setBackground(bg);
            n.setPadding(dp(12), dp(10), dp(12), dp(10));
            box.addView(n, margins(0, 0, 0, dp(6)));
        }
        TextView body = rich(items);
        box.addView(body);
        if (buttonLabel != null) {
            TextView btn = pill(buttonLabel, ACCENT, 15, true);
            btn.setOnClickListener(v -> buttonAction.run());
            box.addView(btn, margins(0, dp(16), 0, dp(4)));
        }
        ScrollView sv = new ScrollView(this);
        sv.addView(box);
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(sv)
                .setPositiveButton("Got it", null)
                .show();
    }

    private TextView rich(String[][] items) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (int i = 0; i < items.length; i++) {
            int start = sb.length();
            sb.append(items[i][0]);
            sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(TEXT), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(items[i][1]);
            if (i < items.length - 1) sb.append("\n\n");
        }
        TextView t = text("", 15, MUTED, false);
        t.setText(sb);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(8), 0, 0);
        return t;
    }

    private TextView infoLine(String s) {
        TextView t = text(s, 14, MUTED, false);
        t.setPadding(0, dp(12), 0, 0);
        return t;
    }

    // =====================================================================
    // Lifecycle & refresh
    // =====================================================================

    @Override
    protected void onResume() {
        super.onResume();
        if (crashMode) return;
        stopWatchingOverlay();
        if (turnOnAfterGrant && FilterService.canFilter(this)) {
            turnOnAfterGrant = false;
            Prefs.setOn(this, true);
            FilterService.start(this, null);
        }
        Prefs.get(this).registerOnSharedPreferenceChangeListener(this);
        FilterService.ensure(this); // makes sure the permanent notification is showing
        FilterService.refresh();    // e.g. Usage Access may have just been granted
        if (chooseAppsAfterAccess && FilterService.hasUsageAccess(this)) {
            chooseAppsAfterAccess = false;
            if (Prefs.pausedPackages(this).isEmpty()) chooseApps();
        }
        Schedule.update(this, false);
        refreshUi();
    }

    @Override
    protected void onPause() {
        if (!crashMode) Prefs.get(this).unregisterOnSharedPreferenceChangeListener(this);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopWatchingOverlay();
        super.onDestroy();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sp, String key) {
        refreshUi();
    }

    private void refreshUi() {
        updatingUi = true;
        int temp = Prefs.temperature(this);
        int intensity = Prefs.intensity(this);
        int dim = Prefs.dim(this);
        boolean on = Prefs.isOn(this);
        boolean snoozed = Snooze.isSnoozed(this);

        stylePower(on, snoozed);
        // Snooze chip only while the filter is on.
        boolean canSnooze = on && !snoozed;
        snoozeBtn.setVisibility(canSnooze ? View.VISIBLE : View.GONE);

        boolean locked = Prefs.locked(this);
        for (TextView tv : new TextView[]{tempValue, intensityValue, dimValue}) {
            tv.setPaintFlags(locked ? tv.getPaintFlags() & ~android.graphics.Paint.UNDERLINE_TEXT_FLAG
                    : tv.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG); // underlined = tap to type
            tv.setAlpha(locked ? 0.6f : 1f);
        }
        lockBtn.setText(locked ? "Locked" : "Unlocked");
        android.graphics.drawable.Drawable lk = getDrawable(locked ? R.drawable.ic_lock : R.drawable.ic_lock_open).mutate();
        lk.setTint(TEXT);
        lk.setBounds(0, 0, dp(16), dp(16));
        lockBtn.setCompoundDrawables(lk, null, null, null);
        lockBtn.setCompoundDrawablePadding(dp(6));
        lockBtn.setContentDescription(locked ? "Sliders locked. Double-tap to unlock." : "Sliders unlocked. Double-tap to lock.");
        tempBar.setContentDescription("Colour temperature slider");
        intensityBar.setContentDescription("Colour intensity slider");
        dimBar.setContentDescription("Screen dim slider");
        for (SeekBar sb : new SeekBar[]{tempBar, intensityBar, dimBar}) {
            sb.setEnabled(!locked);
            sb.setAlpha(1f); // handle stays bright; Android already softens the track when locked
        }
        saveBtn.setAlpha(locked ? 0.4f : 1f);
        tempBar.setProgress((Prefs.TEMP_MAX - temp) / 100);
        intensityBar.setProgress(intensity);
        dimBar.setProgress(dim);
        tempValue.setText(ColorUtil.tempLabel(temp));
        intensityValue.setText(intensity + "%");
        dimValue.setText(dim + "%");
        tempValue.setContentDescription("Colour temperature, " + tempValue.getText() + (locked ? "" : ". Double-tap to type an exact value."));
        intensityValue.setContentDescription("Colour intensity, " + intensityValue.getText() + (locked ? "" : ". Double-tap to type an exact value."));
        dimValue.setContentDescription("Screen dim, " + dimValue.getText() + (locked ? "" : ". Double-tap to type an exact value."));
        blueLabel.setText("Blue light blocked: ~" + ColorUtil.blueBlockedPercent(temp, intensity, dim) + "%");

        String sig = presetSignature();
        if (!sig.equals(presetSig)) rebuildPresets();
        refreshPresetHighlight();

        // schedule
        int mode = Prefs.scheduleMode(this);
        int selectedIdx = mode == Schedule.MODE_SUN ? 1 : mode == Schedule.MODE_FIXED ? 2 : 0;
        for (int i = 0; i < 3; i++) {
            stylePill(schedBtns[i], SURFACE_2, i == selectedIdx);
            schedBtns[i].setTypeface(i == selectedIdx ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        sunRow.setVisibility(mode == Schedule.MODE_SUN ? View.VISIBLE : View.GONE);
        fixedRow.setVisibility(mode == Schedule.MODE_FIXED ? View.VISIBLE : View.GONE);
        scheduleStatus.setVisibility(mode == Schedule.MODE_OFF ? View.GONE : View.VISIBLE);
        scheduleStatus.setText(scheduleText());
        fixedOnBtn.setText("On at " + fmtMinutes(Prefs.fixedOn(this)));
        fixedOffBtn.setText("Off at " + fmtMinutes(Prefs.fixedOff(this)));
        boolean needExact = false;
        if (Build.VERSION.SDK_INT >= 31 && mode != Schedule.MODE_OFF) {
            AlarmManager am = getSystemService(AlarmManager.class);
            needExact = am != null && !am.canScheduleExactAlarms();
        }
        exactAlarmBtn.setVisibility(needExact ? View.VISIBLE : View.GONE);

        keepNotifSwitch.setChecked(Prefs.keepNotification(this));
        updateKeepNotifHint(Prefs.keepNotification(this));
        boolean pauseOn = Prefs.pauseApps(this);
        boolean usage = FilterService.hasUsageAccess(this);
        int chosenApps = Prefs.pausedPackages(this).size();
        pauseSwitch.setChecked(pauseOn);
        pauseAccessBtn.setVisibility(pauseOn && !usage ? View.VISIBLE : View.GONE);
        pauseChooseBtn.setVisibility(pauseOn && usage ? View.VISIBLE : View.GONE);
        pauseChooseBtn.setText(chosenApps == 0 ? "Choose apps"
                : "Choose apps (" + chosenApps + " chosen)");
        for (int i = 0; i < 2; i++) {
            boolean selCol = Prefs.presetColumns(this) == i + 2;
            stylePill(colBtns[i], SURFACE_2, selCol);
            colBtns[i].setTypeface(selCol ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        fadesSwitch.setChecked(Prefs.fades(this));

        // permissions
        boolean overlayOk = FilterService.canFilter(this);
        boolean notifOk = hasNotifPermission();
        PowerManager pm = getSystemService(PowerManager.class);
        boolean batteryOk = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        overlayBtn.setVisibility(overlayOk ? View.GONE : View.VISIBLE);
        notifBtn.setVisibility(notifOk ? View.GONE : View.VISIBLE);
        batteryBtn.setVisibility(batteryOk ? View.GONE : View.VISIBLE);
        setupPermCard.setVisibility(overlayOk && notifOk && batteryOk ? View.GONE : View.VISIBLE);

        a11yStatus.setText(FilterAccessibilityService.isActive() ? "\u2713 On" : "Off");
        boolean anyHidden = Prefs.anyPresetHidden(this);
        restoreBtn.setEnabled(anyHidden);
        restoreBtn.setAlpha(anyHidden ? 1f : 0.4f);

        refreshIconsAndHome();
        refreshSetup(overlayOk, notifOk, batteryOk);
        updatingUi = false;
    }

    private void onPowerTapped() {
        if (Snooze.isSnoozed(this)) { // tapping while snoozed = resume now
            Snooze.resume(this);
            return;
        }
        boolean turnOn = !Prefs.isOn(this);
        Snooze.clear(this);
        if (turnOn && !FilterService.canFilter(this)) {
            turnOnAfterGrant = true;
            openOverlaySettings();
            return;
        }
        Prefs.setOn(this, turnOn);
        if (turnOn) FilterService.start(this, null);
        refreshUi();
    }

    private void stylePower(boolean on, boolean snoozed) {
        String status, hint;
        if (snoozed) {
            status = "Snoozed until " + DateFormat.getTimeFormat(this).format(new Date(Prefs.snoozeUntil(this)));
            hint = "Tap to resume";
        } else {
            status = on ? "Filter on" : "Filter off";
            hint = on ? "Tap to turn off" : "Tap to turn on";
        }
        fadePowerCard(on ? ACCENT : SURFACE_2);
        // Screen readers: say the state and what a double-tap does.
        powerCard.setContentDescription(status + ". " + (snoozed ? "Double-tap to resume."
                : on ? "Double-tap to turn off." : "Double-tap to turn on."));
        // Bold status on top, smaller and lighter instruction underneath.
        SpannableStringBuilder sb = new SpannableStringBuilder(status + "\n" + hint);
        sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, status.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        int h = status.length() + 1;
        sb.setSpan(new android.text.style.RelativeSizeSpan(0.72f), h, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(on ? 0xD9FFFFFF : MUTED), h, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        powerBtn.setTypeface(Typeface.DEFAULT);
        powerBtn.setLineSpacing(dp(2), 1f);
        powerBtn.setText(sb);
    }

    // ---------------- Schedule helpers ----------------

    private String scheduleText() {
        if (Prefs.scheduleMode(this) == Schedule.MODE_FIXED) {
            return "Same times every day: on at " + fmtMinutes(Prefs.fixedOn(this)) + ", off at " + fmtMinutes(Prefs.fixedOff(this)) + ".";
        }
        if (!Prefs.hasLocation(this)) return "On at sunset, off at sunrise. Enter your postcode or town; sun times are worked out on your phone.";
        String s = "On at sunset, off at sunrise \u00b7 " + Prefs.placeName(this);
        long[] t = Schedule.today(this);
        if (t != null) {
            java.text.DateFormat f = DateFormat.getTimeFormat(this);
            s += "\nSunrise " + f.format(new Date(t[0])) + " \u00b7 Sunset " + f.format(new Date(t[1]));
        }
        return s;
    }

    /** Hides the keyboard and takes focus off the postcode box. */
    private void hideKeyboard() {
        if (placeInput == null) return;
        android.view.inputmethod.InputMethodManager imm =
                getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(placeInput.getWindowToken(), 0);
        placeInput.clearFocus();
    }

    private void lookUpPlace() {
        hideKeyboard();
        String text = placeInput.getText().toString();
        if (text.trim().isEmpty()) return;
        Locations.Place p = Locations.resolveOffline(text);
        if (p != null) {
            savePlace(p);
            return;
        }
        scheduleStatus.setText("Looking up\u2026");
        new Thread(() -> {
            Locations.Place g = Locations.resolveWithGeocoder(getApplicationContext(), text);
            runOnUiThread(() -> {
                if (g != null) {
                    savePlace(g);
                } else {
                    refreshUi();
                    Toast.makeText(this, "Couldn't find that. Try a postcode like WV1 4AA.", Toast.LENGTH_LONG).show();
                }
            });
        }).start();
    }

    private void savePlace(Locations.Place p) {
        Prefs.setLocation(this, p.label, p.lat, p.lon);
        placeInput.setText("");
        Schedule.update(this, true);
        refreshUi();
        Toast.makeText(this, "Location set \u2713", Toast.LENGTH_SHORT).show();
    }

    private String fmtMinutes(int m) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, m / 60);
        cal.set(java.util.Calendar.MINUTE, m % 60);
        return DateFormat.getTimeFormat(this).format(cal.getTime());
    }

    private void pickTime(boolean onTime) {
        int cur = onTime ? Prefs.fixedOn(this) : Prefs.fixedOff(this);
        new android.app.TimePickerDialog(this, (tp, h, min) -> {
            if (onTime) Prefs.setFixedOn(this, h * 60 + min); else Prefs.setFixedOff(this, h * 60 + min);
            Schedule.update(this, true);
        }, cur / 60, cur % 60, DateFormat.is24HourFormat(this)).show();
    }

    private void askExactAlarms() {
        if (Build.VERSION.SDK_INT >= 31) {
            startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private void chooseSnooze() {
        String[] labels = {"5 minutes", "15 minutes", "30 minutes", "1 hour"};
        int[] mins = {5, 15, 30, 60};
        new AlertDialog.Builder(this)
                .setTitle("Snooze for\u2026")
                .setItems(labels, (d, which) -> {
                    Snooze.start(this, mins[which]);
                    FilterService.ensure(this);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // =====================================================================
    // Permissions
    // =====================================================================

    private void openOverlaySettings() {
        // Xiaomi / Redmi / POCO: open this app's own permission page, so there's no list to scroll.
        if (openXiaomiPermissionPage()) return;
        Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
        // Ask Settings to scroll to and highlight this app (many phones honour this; others ignore it).
        Bundle args = new Bundle();
        args.putString(":settings:fragment_args_key", getPackageName());
        i.putExtra(":settings:fragment_args_key", getPackageName());
        i.putExtra(":settings:show_fragment_args", args);
        watchOverlayGrant();
        try {
            startActivity(i);
            Toast.makeText(this, "Find WarmFrame and switch it on", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        }
    }

    private boolean openXiaomiPermissionPage() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase(java.util.Locale.ROOT);
        if (!(maker.contains("xiaomi") || maker.contains("redmi") || maker.contains("poco"))) return false;
        String[] pages = {
                "com.miui.permcenter.permissions.PermissionsEditorActivity",    // newer MIUI / HyperOS
                "com.miui.permcenter.permissions.AppPermissionsEditorActivity"  // older MIUI
        };
        for (String page : pages) {
            Intent i = new Intent("miui.intent.action.APP_PERM_EDITOR")
                    .setClassName("com.miui.securitycenter", page)
                    .putExtra("extra_pkgname", getPackageName());
            try {
                watchOverlayGrant();
                startActivity(i);
                Toast.makeText(this, "Switch on \u2018Display pop-up windows\u2019", Toast.LENGTH_LONG).show();
                return true;
            } catch (RuntimeException ignored) {
                // Not on this version: try the next one, then fall back to Android's list.
            }
        }
        return false;
    }

    /** As soon as the permission is switched on, jump straight back into the app. */
    private void watchOverlayGrant() {
        stopWatchingOverlay();
        AppOpsManager ops = getSystemService(AppOpsManager.class);
        if (ops == null) return;
        overlayWatcher = (op, pkg) -> {
            if (!getPackageName().equals(pkg)) return;
            getWindow().getDecorView().postDelayed(() -> {
                if (Settings.canDrawOverlays(this)) {
                    stopWatchingOverlay();
                    startActivity(new Intent(this, MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
                }
            }, 300);
        };
        try {
            ops.startWatchingMode(AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, getPackageName(), overlayWatcher);
        } catch (RuntimeException e) {
            overlayWatcher = null;
        }
    }

    private void stopWatchingOverlay() {
        if (overlayWatcher == null) return;
        AppOpsManager ops = getSystemService(AppOpsManager.class);
        if (ops != null) {
            try {
                ops.stopWatchingMode(overlayWatcher);
            } catch (RuntimeException ignored) {
            }
        }
        overlayWatcher = null;
    }

    private boolean hasNotifPermission() {
        return Build.VERSION.SDK_INT < 33
                || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void askNotifications() {
        if (Build.VERSION.SDK_INT < 33 || hasNotifPermission()) return;
        if (!askedNotifOnce) {
            askedNotifOnce = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        } else {
            // Android stops showing the prompt after a refusal, so open the app's notification settings.
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        FilterService.ensure(this);
        refreshUi();
    }

    private void askBattery() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (RuntimeException e) {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        }
    }

    // =====================================================================
    // App icon & home screen
    // =====================================================================

    private LinearLayout iconCell(LinearLayout row, int index) {
        LinearLayout cell = iconCellBase(row, AppIcons.NAMES[index]);
        ((ImageView) cell.getChildAt(0)).setImageResource(AppIcons.RES[index]);
        cell.setOnClickListener(v -> {
            if (AppIcons.current(this) == index) return;
            AppIcons.set(this, index);
            refreshIconsAndHome();
            Toast.makeText(this, "Icon changed \u2713 Re-add it to your home screen if it disappears",
                    Toast.LENGTH_LONG).show();
        });
        return cell;
    }

    private LinearLayout iconCellBase(LinearLayout row, String label) {
        LinearLayout cell = vbox();
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(8), dp(2), dp(8));
        cell.addView(roundImage(), new LinearLayout.LayoutParams(dp(46), dp(46)));
        TextView name = text(label, 12, TEXT, false);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(6), 0, 0);
        cell.addView(name);
        row.addView(cell, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return cell;
    }

    private ImageView roundImage() {
        ImageView img = new ImageView(this);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFF000000);
        img.setBackground(circle);
        img.setClipToOutline(true);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return img;
    }

    private void refreshIconsAndHome() {
        int cur = AppIcons.current(this);
        for (int i = 0; i < iconCells.length; i++) styleIconCell(iconCells[i], i == cur);
    }

    private void styleIconCell(LinearLayout cell, boolean sel) {
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(14));
        ring.setColor(sel ? (ACCENT & 0x00FFFFFF) | 0x1A000000 : 0x00000000);
        if (sel) ring.setStroke(dp(2), ACCENT);
        cell.setBackground(ring);
        cell.setAlpha(sel ? 1f : 0.65f);
        ((TextView) cell.getChildAt(1)).setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    // =====================================================================
    // First-run setup
    // =====================================================================

    private LinearLayout buildSetupCard(int pad) {
        setupCard = vbox();
        setupCard.setPadding(pad, dp(8), pad, pad);
        setupCard.addView(text("Quick setup", 22, TEXT, true));
        TextView sub = text("Three taps and you're done. Each button opens an Android screen: switch WarmFrame "
                + "on there, then come back.", 14, MUTED, false);
        sub.setPadding(0, dp(4), 0, dp(4));
        setupCard.addView(sub);

        step1Btn = step("1", "Let WarmFrame tint your screen", "Required.", v -> openOverlaySettings());
        step2Btn = step("2", "Show the on/off controls in notifications", "Recommended.", v -> askNotifications());
        step3Btn = step("3", "Stop your phone closing it", "Recommended. Keeps the filter on.", v -> askBattery());

        finishBtn = pill("Finish and turn on the filter", ACCENT, 17, true);
        finishBtn.setPadding(dp(16), dp(16), dp(16), dp(16));
        finishBtn.setOnClickListener(v -> {
            Prefs.setSetupDone(this, true);
            if (FilterService.canFilter(this)) {
                Prefs.setOn(this, true);
                FilterService.start(this, null);
            }
            refreshUi();
            showTab(0);
        });
        setupCard.addView(finishBtn, margins(0, dp(20), 0, 0));

        TextView skip = text("Skip for now", 14, MUTED, false);
        skip.setGravity(Gravity.CENTER);
        skip.setPadding(0, dp(16), 0, dp(8));
        skip.setOnClickListener(v -> {
            Prefs.setSetupDone(this, true);
            refreshUi();
            showTab(0);
        });
        setupCard.addView(skip);
        return setupCard;
    }

    private TextView step(String num, String title, String detail, View.OnClickListener l) {
        LinearLayout c = card(setupCard);
        c.addView(text(num + ".  " + title, 16, TEXT, true));
        TextView d = text(detail, 13, MUTED, false);
        d.setPadding(0, dp(2), 0, dp(10));
        c.addView(d);
        TextView b = pill("Allow", SURFACE_2, 15, false);
        b.setOnClickListener(l);
        c.addView(b);
        return b;
    }

    private void refreshSetup(boolean overlayOk, boolean notifOk, boolean batteryOk) {
        boolean inSetup = !Prefs.setupDone(this);
        setupCard.setVisibility(inSetup ? View.VISIBLE : View.GONE);
        setupScroll.setVisibility(inSetup ? View.VISIBLE : View.GONE);
        pagerFrame.setVisibility(inSetup ? View.GONE : View.VISIBLE);
        powerCard.setVisibility(inSetup ? View.GONE : View.VISIBLE);
        tabRow.setVisibility(inSetup ? View.GONE : View.VISIBLE);
        if (inSetup) {
            snoozeBtn.setVisibility(View.GONE);
        }
        markStep(step1Btn, overlayOk);
        markStep(step2Btn, notifOk);
        markStep(step3Btn, batteryOk);
        finishBtn.setEnabled(overlayOk);
        finishBtn.setAlpha(overlayOk ? 1f : 0.4f);
        finishBtn.setText(overlayOk ? "Finish and turn on the filter" : "Finish (do step 1 first)");
    }

    private void markStep(TextView b, boolean done) {
        b.setText(done ? "\u2713  Done" : "Allow");
        b.setEnabled(!done);
        b.setAlpha(done ? 0.6f : 1f);
    }

    // =====================================================================
    // Tabs
    // =====================================================================

    private TextView tab(String label, int index) {
        TextView t = text(label, 15, TEXT, false);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(0, dp(12), 0, dp(12));
        t.setOnClickListener(v -> showTab(index));
        tabRow.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return t;
    }

    private void showTab(int index) {
        showTab(index, true);
    }

    private void showTab(int index, boolean animate) {
        hideKeyboard();
        currentTab = Math.max(0, Math.min(PAGES - 1, index));
        for (int i = 0; i < tabs.length; i++) {
            styleTab(tabs[i], i == currentTab);
            tabs[i].setSelected(i == currentTab);
            tabs[i].setContentDescription(tabs[i].getText() + " tab");
        }
        if (pageWidth == 0) return; // positioned once the pages have been measured
        float target = -currentTab * pageWidth;
        strip.animate().cancel();
        if (animate) {
            strip.animate().translationX(target).setDuration(220)
                    .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        } else {
            strip.setTranslationX(target);
        }
    }

    private void sizePages(int w) {
        pageWidth = w;
        for (ScrollView sv : pageScrolls) {
            android.view.ViewGroup.LayoutParams lp = sv.getLayoutParams();
            lp.width = w;
            sv.setLayoutParams(lp);
        }
        android.view.ViewGroup.LayoutParams slp = strip.getLayoutParams();
        slp.width = w * PAGES;
        strip.setLayoutParams(slp);
        strip.setTranslationX(-currentTab * w);
    }

    private void styleTab(TextView t, boolean selected) {
        t.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setTextColor(selected ? TEXT : MUTED);
        if (selected) {
            GradientDrawable line = new GradientDrawable();
            line.setColor(ACCENT); // accent underline on the selected tab
            line.setCornerRadius(dp(2));
            LayerDrawable bg = new LayerDrawable(new android.graphics.drawable.Drawable[]{line});
            bg.setLayerGravity(0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            bg.setLayerHeight(0, dp(3));
            bg.setLayerWidth(0, dp(40));
            t.setBackground(bg);
        } else {
            t.setBackground(null);
        }
    }

    // ---------------- Swipe between tabs ----------------

    private boolean touchStartedOnSlider, dragging, verticalLock;
    private float downX, downY;
    private int touchSlop;
    private android.view.VelocityTracker velocity;

    /** Lets the pages follow your finger left/right, then snaps to the nearest tab. */
    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        // Tapping anywhere outside the postcode box closes the keyboard.
        if (e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN && placeInput != null && placeInput.hasFocus()) {
            android.graphics.Rect r = new android.graphics.Rect();
            placeInput.getGlobalVisibleRect(r);
            if (!r.contains((int) e.getRawX(), (int) e.getRawY())) hideKeyboard();
        }
        if (crashMode || pagerFrame == null || (customiseLayer != null && customiseLayer.getVisibility() == View.VISIBLE) || pagerFrame.getVisibility() != View.VISIBLE || pageWidth == 0) {
            return super.dispatchTouchEvent(e);
        }
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN: {
                downX = e.getRawX();
                downY = e.getRawY();
                dragging = false;
                verticalLock = false;
                android.graphics.Rect r = new android.graphics.Rect();
                pagerFrame.getGlobalVisibleRect(r);
                touchStartedOnSlider = isOnSlider(downX, downY) || !r.contains((int) downX, (int) downY);
                if (editMode && presetBox != null) { // dragging presets, not swiping tabs
                    android.graphics.Rect pr = new android.graphics.Rect();
                    presetBox.getGlobalVisibleRect(pr);
                    if (pr.contains((int) downX, (int) downY)) touchStartedOnSlider = true;
                }
                if (velocity != null) velocity.recycle();
                velocity = android.view.VelocityTracker.obtain();
                velocity.addMovement(e);
                break;
            }
            case android.view.MotionEvent.ACTION_MOVE: {
                if (velocity != null) velocity.addMovement(e);
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (!dragging && !verticalLock && !touchStartedOnSlider) {
                    if (Math.abs(dy) > touchSlop && Math.abs(dy) >= Math.abs(dx)) {
                        verticalLock = true; // normal up/down scrolling
                    } else if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.2f) {
                        dragging = true;
                        strip.animate().cancel();
                        android.view.MotionEvent cancel = android.view.MotionEvent.obtain(e);
                        cancel.setAction(android.view.MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel); // stop buttons/scrolling reacting
                        cancel.recycle();
                    }
                }
                if (dragging) {
                    float x = -currentTab * pageWidth + dx;
                    float min = -(PAGES - 1f) * pageWidth;
                    if (x > 0) x = x / 3f;                     // rubber-band at the ends
                    if (x < min) x = min + (x - min) / 3f;
                    strip.setTranslationX(x);
                    return true;
                }
                break;
            }
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL: {
                if (dragging) {
                    float dx = e.getRawX() - downX;
                    float vx = 0;
                    if (velocity != null) {
                        velocity.addMovement(e);
                        velocity.computeCurrentVelocity(1000);
                        vx = velocity.getXVelocity();
                    }
                    int target = currentTab;
                    if (e.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                        if (dx < -pageWidth / 3f || vx < -dp(500)) target++;
                        else if (dx > pageWidth / 3f || vx > dp(500)) target--;
                    }
                    dragging = false;
                    if (velocity != null) { velocity.recycle(); velocity = null; }
                    showTab(target, true);
                    return true;
                }
                if (velocity != null) { velocity.recycle(); velocity = null; }
                break;
            }
        }
        return super.dispatchTouchEvent(e);
    }

    private boolean isOnSlider(float x, float y) {
        // Only the Colour tab has sliders, and locked sliders can't be dragged, so they shouldn't block swiping.
        if (currentTab != 0 || Prefs.locked(this)) return false;
        for (SeekBar sb : new SeekBar[]{tempBar, intensityBar, dimBar}) {
            if (sb == null || !sb.isShown() || !sb.isEnabled()) continue;
            android.graphics.Rect r = new android.graphics.Rect();
            if (!sb.getGlobalVisibleRect(r)) continue; // off screen (another tab is showing)
            r.inset(0, -dp(4));
            if (r.contains((int) x, (int) y)) return true;
        }
        return false;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (crashMode) return;
        out.putInt("tab", currentTab);
        out.putBoolean("customise", customiseLayer != null && customiseLayer.getVisibility() == View.VISIBLE);
    }

    /** Outfit Bold for the logo (SIL Open Font License); falls back to the system bold font. */
    private Typeface logoFont() {
        try {
            return new Typeface.Builder(getAssets(), "outfit.ttf").setFontVariationSettings("'wght' 700").build();
        } catch (RuntimeException e) {
            return Typeface.DEFAULT_BOLD;
        }
    }

    private void showCustomise(boolean show) {
        if (customiseLayer == null) return;
        hideKeyboard();
        customiseLayer.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) customiseLayer.requestApplyInsets();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (customiseLayer != null && customiseLayer.getVisibility() == View.VISIBLE) {
            showCustomise(false);
            return;
        }
        super.onBackPressed();
    }

    /** Keeps a screen clear of the status bar, camera cut-out, navigation bar and keyboard. */
    @SuppressWarnings("deprecation")
    private WindowInsets padForBars(View v, WindowInsets insets) {
        int top, bottom;
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
            top = bars.top;
            bottom = Math.max(bars.bottom, ime.bottom);
        } else {
            top = insets.getSystemWindowInsetTop();
            bottom = insets.getSystemWindowInsetBottom();
        }
        v.setPadding(0, top, 0, bottom);
        return insets;
    }

    // =====================================================================
    // Small UI helpers
    // =====================================================================

    private LinearLayout vbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout hbox() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        return l;
    }

    private LinearLayout page(int pad) {
        LinearLayout p = vbox();
        p.setPadding(pad, dp(4), pad, dp(24));
        return p;
    }

    /** A rounded dark card. */
    private LinearLayout card(LinearLayout parent) {
        LinearLayout c = vbox();
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(SURFACE);
        bg.setCornerRadius(dp(26));
        c.setBackground(bg);
        c.setPadding(dp(16), dp(14), dp(16), dp(16));
        parent.addView(c, margins(0, dp(12), 0, 0));
        return c;
    }

    private TextView heading(String s) {
        TextView t = text(s, 12, MUTED, true);
        t.setLetterSpacing(0.1f);
        return t;
    }

    private TextView text(String s, int sp, int colour, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    /** A rounded, tappable pill button with a ripple. */
    private TextView pill(String s, int colour, int sp, boolean bold) {
        TextView b = text(s, sp, TEXT, bold);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        b.setClickable(true);
        b.setFocusable(true);
        stylePill(b, colour, false);
        return b;
    }

    private GradientDrawable powerShape;
    private int powerColour;
    private android.animation.ValueAnimator powerAnim;

    /** Fades the on/off card smoothly from its current colour to the new one. */
    private void fadePowerCard(int target) {
        if (powerShape == null) {
            powerShape = new GradientDrawable();
            powerShape.setCornerRadius(dp(22));
            powerShape.setColor(target);
            powerColour = target;
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(0xFFFFFFFF);
            mask.setCornerRadius(dp(22));
            powerCard.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), powerShape, mask));
            return;
        }
        if (target == powerColour) return;
        if (powerAnim != null) powerAnim.cancel();
        powerAnim = android.animation.ValueAnimator.ofArgb(powerColour, target);
        powerAnim.setDuration(250);
        powerAnim.addUpdateListener(a -> {
            powerColour = (int) a.getAnimatedValue();
            powerShape.setColor(powerColour);
        });
        powerAnim.start();
    }

    private void stylePill(View b, int colour) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(dp(22));
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(22));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape, mask));
    }

    private void stylePill(TextView b, int colour, boolean outlined) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(colour);
        shape.setCornerRadius(dp(22));
        if (outlined) shape.setStroke(dp(2), ACCENT_LIGHT);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(22));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), shape, mask));
        b.invalidate();
    }

    private RadioButton radio(RadioGroup g, String label) {
        RadioButton r = new RadioButton(this);
        r.setText(label);
        r.setTextSize(15);
        r.setTextColor(TEXT);
        r.setButtonTintList(ColorStateList.valueOf(ACCENT));
        r.setId(View.generateViewId());
        r.setPadding(dp(4), dp(6), 0, dp(6));
        g.addView(r);
        return r;
    }

    private SeekBar slider(LinearLayout parent, int max, IntConsumer onUserChange) {
        SeekBar s = new SeekBar(this) {
            @Override protected void drawableStateChanged() {
                super.drawableStateChanged();
                // Keep the handle bright when locked (Android fades disabled sliders).
                if (getThumb() != null) getThumb().setAlpha(255);
            }
        };
        s.setMax(max);
        s.setPadding(dp(14), dp(14), dp(14), dp(10));
        styleSlider(s);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int p, boolean fromUser) {
                if (fromUser && !updatingUi) onUserChange.accept(p);
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });
        parent.addView(s);
        return s;
    }

    /** Thick rounded track with a filled part in the accent colour, and a large round handle. */
    private void styleSlider(SeekBar s) {
        GradientDrawable track = new GradientDrawable();
        track.setColor(SURFACE_2);
        track.setCornerRadius(dp(8));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(ACCENT);
        fill.setCornerRadius(dp(8));
        android.graphics.drawable.ClipDrawable fillClip =
                new android.graphics.drawable.ClipDrawable(fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{track, fillClip});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        layers.setLayerHeight(0, dp(14));
        layers.setLayerHeight(1, dp(14));
        layers.setLayerGravity(0, Gravity.CENTER_VERTICAL);
        layers.setLayerGravity(1, Gravity.CENTER_VERTICAL);
        s.setProgressDrawable(layers);
        if (Build.VERSION.SDK_INT >= 29) {
            s.setMinHeight(dp(14));
            s.setMaxHeight(dp(14));
        }
        GradientDrawable thumb = new GradientDrawable();
        thumb.setShape(GradientDrawable.OVAL);
        thumb.setColor(ACCENT_LIGHT);
        thumb.setStroke(dp(4), SURFACE);
        thumb.setSize(dp(28), dp(28));
        s.setThumb(thumb);
        s.setSplitTrack(false);
        s.setThumbOffset(dp(14));
    }

    private LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(l, t, r, b);
        return lp;
    }

    private LinearLayout.LayoutParams weighted(int sideMargin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(sideMargin, 0, sideMargin, 0);
        return lp;
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "";
        }
    }

    /** Colours a switch with the accent instead of Android's default teal. */
    private void tintSwitch(Switch sw) {
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{ACCENT_LIGHT, 0xFFBDBDC4}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{mix(SURFACE_2, ACCENT, 0.6f), SURFACE_2}));
    }

    private Switch settingSwitch(LinearLayout parent, String label) {
        Switch sw = new Switch(this);
        tintSwitch(sw);
        sw.setText(label);
        sw.setTextColor(TEXT);
        sw.setTextSize(15);
        sw.setPadding(0, dp(10), 0, dp(6));
        parent.addView(sw);
        return sw;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
