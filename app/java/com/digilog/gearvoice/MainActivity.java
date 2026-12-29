package com.digilog.gearvoice;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.IBinder;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * Landscape automotive settings screen for GearVoice v0.7.0, drawn for 1920x720 and scaled to any other size (fitScreen).
 *  - Five pages: gear voice + reverse chime, ambient colours, seat belt reminder + start sound, sudden launch warning, sound type.
 *  - Automatic Korean / English UI matching AVN system language (persist.sys.language / Locale).
 *  - 8 selectable voice packs per gear (D/R/N/P), with dedicated Play button and Apply-to-All.
 *  - Selecting a gear card switches editing target WITHOUT auto-playing; Play or Pack button previews immediately.
 *  - Volume sliders strictly attenuate (0..100%); never touches car system/navi/media volumes.
 *  - Creator signature: Digilog-ELM (top-right corner).
 *  - The ambient page exists only on cars whose ambient light we can control.
 */
public final class MainActivity extends Activity implements VoiceService.StateListener {
    private static final int BG = 0xFF0C121E;
    private static final int PANEL = 0xFF151E2E;
    private static final int CARD_INNER = 0xFF1B273B;
    private static final int CARD_SELECTED = 0xFF182A46;
    private static final int BORDER = 0xFF2B3B54;
    private static final int ACCENT = 0xFF38BDF8;
    private static final int ACCENT_FILL = 0xFF163A59;
    private static final int TEXT = 0xFFF1F5F9;
    private static final int MUTED = 0xFF94A3B8;
    private static final int GREEN = 0xFF22C55E;
    private static final int GREEN_FILL = 0xFF14532D;
    private static final int RED = 0xFFEF4444;
    private static final int RED_FILL = 0xFF5B1B1F;
    private static final int AMBER = 0xFFFBBF24;
    private static final int SIG_TEXT = 0xFF93C5FD;
    private static final int SIG_FILL = 0xFF142744;

    private static final char[] GEARS = {'d', 'r', 'n', 'p'};
    private static final String[] GEAR_CODES = {"D", "R", "N", "P"};
    private static final int[] GEAR_COLORS = {0xFF4ADE80, 0xFFF87171, 0xFFFDE047, 0xFF60A5FA};

    private VoicePrefs prefs;
    private VoiceService service;
    private boolean bound;
    private boolean ko;
    private boolean tall;
    private boolean hasAmbient;
    private int selectedGearIdx = 0; // default: D
    private int page = 0;
    private int colorGearIdx = 0;
    private final Button[] tabBtns = new Button[5];
    private final View[] pages = new View[5];
    private Button btnRandom;
    private Button btnAmb;
    private TextView tvAmbStat;
    private final LinearLayout[] colorGearViews = new LinearLayout[4];
    private final View[] colorDots = new View[4];
    private final View[] swatches = new View[VoicePrefs.PALETTE.length];
    private Button btnReverse;
    private Button btnBelt;
    private final Button[] seatBtns = new Button[2];
    private final Button[] beltBtns = new Button[VoicePrefs.BELT_PACKS.length];
    private Button btnStart;
    private final Button[] startBtns = new Button[VoicePrefs.START_SOUNDS.length + 1];
    private final Button[] startRemoteBtns = new Button[2];
    private final Button[] startDelayBtns = new Button[VoicePrefs.MAX_DELAY_SEC + 1];
    private final LinearLayout[] soundCards = new LinearLayout[2]; // A, B
    private final TextView[] soundStates = new TextView[2];
    private TextView tvSoundSum;

    private Button btnAccel;
    private final TextView[] accelValues = new TextView[2]; // speed, pedal
    private final SeekBar[] accelBars = new SeekBar[2];
    private final Button[] accelDirBtns = new Button[2]; // or less, or more
    private TextView tvAccelSum;
    private final Button[] accelBtns = new Button[VoicePrefs.ACCEL_VOICES];

    private Button btnMaster;
    private TextView tvGearBadgeLive;
    private TextView tvConnBadge;
    private TextView tvEditTitle;
    private TextView tvStatusLine;
    private TextView tvVolValue;
    private SeekBar seekVolume;

    private final LinearLayout[] gearCardViews = new LinearLayout[4];
    private final TextView[] gearPackLabels = new TextView[4];
    private final Button[] gearToggleBtns = new Button[4];
    private final Button[] packBtns = new Button[VoicePrefs.PACK_COUNT];

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((VoiceService.LocalBinder) binder).getService();
            bound = true;
            service.setStateListener(MainActivity.this);
            refreshDaemonState();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            if (service != null) service.setStateListener(null);
            service = null;
            bound = false;
            refreshDaemonState();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ko = UiLang.isKorean();
        hasAmbient = UiLang.hasAmbient();
        prefs = new VoicePrefs(this);
        fitScreen();
        startService(new Intent(this, VoiceService.class));
        setContentView(buildUi());
        refreshAllControls();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (ko != UiLang.isKorean()) {
            recreate();
            return;
        }
        refreshAllControls();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        fitScreen(); // Android has just put its own density back
    }

    @Override
    protected void onStart() {
        super.onStart();
        bindService(new Intent(this, VoiceService.class), conn, Context.BIND_AUTO_CREATE);
    }

    @Override
    protected void onStop() {
        if (bound) {
            if (service != null) service.setStateListener(null);
            unbindService(conn);
            bound = false;
        }
        super.onStop();
    }

    @Override
    public void onDaemonStateChanged() {
        refreshDaemonState();
    }

    // ---- UI Construction ----

    /** Scales every dp and sp so the whole page fits; squarer 8" screens get a narrower, taller page to keep the text large. */
    private void fitScreen() {
        DisplayMetrics m = getResources().getDisplayMetrics();
        tall = m.heightPixels * 2 > m.widthPixels;
        m.density = tall ? Math.min(m.widthPixels / 960f, m.heightPixels / 540f)
                : Math.min(m.widthPixels / 1280f, m.heightPixels / 480f);
        m.scaledDensity = m.density;
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(18), dp(12), dp(18), dp(12));

        root.addView(buildHeader(), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        bodyLp.topMargin = dp(10);

        LinearLayout leftCol = buildGearColumn();
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 0.37f);
        leftLp.rightMargin = dp(12);
        body.addView(leftCol, leftLp);

        LinearLayout rightCol = buildRightColumn();
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 0.63f);
        body.addView(rightCol, rightLp);

        pages[0] = body;
        pages[1] = hasAmbient ? buildAmbientPage() : new View(this);
        pages[2] = buildBeltStartPage();
        pages[3] = buildAccelPage();
        pages[4] = buildSoundPage();
        FrameLayout stack = new FrameLayout(this);
        for (View p : pages) stack.addView(p, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(stack, bodyLp);
        showPage(page);
        return root;
    }

    private void showPage(int index) {
        page = index;
        for (int i = 0; i < pages.length; i++) {
            pages[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            mark(tabBtns[i], i == index);
            if (i != index) tabBtns[i].setTextColor(MUTED);
        }
    }

    /** Selected / unselected look shared by tabs and choice buttons. */
    private void mark(Button b, boolean selected) {
        b.setTextColor(TEXT);
        b.setBackground(roundRect(selected ? ACCENT_FILL : CARD_INNER, selected ? ACCENT : BORDER, dp(8)));
    }

    private void toggleLook(Button b, boolean on) {
        b.setText(on ? UiLang.on(ko) : UiLang.off(ko));
        b.setTextColor(on ? TEXT : MUTED);
        b.setBackground(roundRect(on ? GREEN_FILL : BG, on ? GREEN : BORDER, dp(8)));
    }

    private View buildHeader() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tabs = tall ? new LinearLayout(this) : bar;

        // Left: App Title + version + subtitle
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(UiLang.appTitle());
        tvTitle.setTextColor(TEXT);
        tvTitle.setTextSize(19f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleRow.addView(tvTitle);

        TextView tvVer = new TextView(this);
        tvVer.setText("v0.7.0");
        tvVer.setTextColor(ACCENT);
        tvVer.setTextSize(11.5f);
        tvVer.setTypeface(Typeface.DEFAULT_BOLD);
        tvVer.setPadding(dp(7), dp(2), dp(7), dp(2));
        tvVer.setBackground(roundRect(ACCENT_FILL, ACCENT, dp(6)));
        LinearLayout.LayoutParams verLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        verLp.leftMargin = dp(8);
        titleRow.addView(tvVer, verLp);

        TextView tvSub = new TextView(this);
        tvSub.setText(UiLang.headerSub(ko));
        tvSub.setTextColor(MUTED);
        tvSub.setTextSize(11.5f);
        tvSub.setSingleLine(true);
        tvSub.setEllipsize(TextUtils.TruncateAt.END);

        titleBox.addView(titleRow);
        titleBox.addView(tvSub);
        bar.addView(titleBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        for (int i = 0; i < tabBtns.length; i++) {
            final int index = i;
            Button t = makeButton(UiLang.tab(i, ko), 13);
            t.setPadding(dp(11), 0, dp(11), 0);
            t.setSingleLine(true);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showPage(index);
                }
            });
            tabBtns[i] = t;
            if (i == 1 && !hasAmbient) t.setVisibility(View.GONE);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    tall ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, dp(40), tall ? 1f : 0f);
            tLp.rightMargin = dp(i < tabBtns.length - 1 ? 5 : tall ? 0 : 9);
            tabs.addView(t, tLp);
        }

        // Live gear badge
        tvGearBadgeLive = new TextView(this);
        tvGearBadgeLive.setText(UiLang.gearLabelPrefix(ko) + " : -");
        tvGearBadgeLive.setTextColor(ACCENT);
        tvGearBadgeLive.setTextSize(14f);
        tvGearBadgeLive.setTypeface(Typeface.DEFAULT_BOLD);
        tvGearBadgeLive.setSingleLine(true);
        tvGearBadgeLive.setPadding(dp(12), dp(6), dp(12), dp(6));
        tvGearBadgeLive.setBackground(roundRect(CARD_INNER, BORDER, dp(8)));
        LinearLayout.LayoutParams gbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gbLp.rightMargin = dp(8);
        bar.addView(tvGearBadgeLive, gbLp);

        // Daemon status pill
        tvConnBadge = new TextView(this);
        tvConnBadge.setText(UiLang.connConnecting(ko));
        tvConnBadge.setTextColor(AMBER);
        tvConnBadge.setTextSize(12f);
        tvConnBadge.setTypeface(Typeface.DEFAULT_BOLD);
        tvConnBadge.setSingleLine(true);
        tvConnBadge.setEllipsize(TextUtils.TruncateAt.END);
        tvConnBadge.setMaxWidth(dp(127));
        tvConnBadge.setPadding(dp(10), dp(6), dp(10), dp(6));
        tvConnBadge.setBackground(roundRect(CARD_INNER, BORDER, dp(8)));
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.rightMargin = dp(10);
        bar.addView(tvConnBadge, cbLp);

        // Master ON/OFF
        btnMaster = makeButton("", 13);
        btnMaster.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setMasterEnabled(!prefs.isMasterEnabled());
                updateMasterButton();
                if (service != null) service.updateChime();
            }
        });
        LinearLayout.LayoutParams masterLp = new LinearLayout.LayoutParams(dp(132), dp(40));
        masterLp.rightMargin = dp(8);
        bar.addView(btnMaster, masterLp);

        // Close button
        Button btnClose = makeButton(UiLang.close(ko), 13);
        btnClose.setBackground(roundRect(CARD_INNER, BORDER, dp(8)));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    finish();
                } catch (SecurityException e) {
                    // D-Audio Plus AMS demands GET_TASKS for finish(); fall back to hiding the task.
                    moveTaskToBack(true);
                }
            }
        });
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(dp(74), dp(40));
        closeLp.rightMargin = dp(10);
        bar.addView(btnClose, closeLp);

        // Creator signature (always top-right corner)
        TextView tvSig = new TextView(this);
        tvSig.setText("Digilog-ELM");
        tvSig.setTextColor(SIG_TEXT);
        tvSig.setTextSize(12f);
        tvSig.setTypeface(Typeface.DEFAULT_BOLD);
        tvSig.setPadding(dp(10), dp(6), dp(10), dp(6));
        tvSig.setBackground(roundRect(SIG_FILL, SIG_TEXT, dp(8)));
        bar.addView(tvSig, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(16), dp(8), dp(16), dp(8));
        header.setBackground(roundRect(PANEL, BORDER, dp(12)));
        header.addView(bar);
        if (tall) header.addView(tabs, row(ViewGroup.LayoutParams.WRAP_CONTENT, 0f, dp(8)));
        return header;
    }

    private LinearLayout buildGearColumn() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        for (int i = 0; i < GEARS.length; i++) {
            LinearLayout card = buildGearCard(i);
            gearCardViews[i] = card;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (i > 0) lp.topMargin = dp(8);
            col.addView(card, lp);
        }
        return col;
    }

    private LinearLayout buildGearCard(final int idx) {
        final char gear = GEARS[idx];
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.setClickable(true);
        // Selecting gear card ONLY switches edit target — does NOT auto-play audio
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedGearIdx = idx;
                refreshGearSelectionAndPacks();
            }
        });

        // Gear badge (D/R/N/P)
        TextView badge = new TextView(this);
        badge.setText(GEAR_CODES[idx]);
        badge.setTextColor(GEAR_COLORS[idx]);
        badge.setTextSize(23f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(roundRect(BG, GEAR_COLORS[idx], dp(10)));
        card.addView(badge, new LinearLayout.LayoutParams(dp(48), dp(48)));

        // Gear name + current voice pack label
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);

        TextView tvName = new TextView(this);
        tvName.setText(UiLang.gearName(idx, ko) + " (" + GEAR_CODES[idx] + ")");
        tvName.setTextColor(TEXT);
        tvName.setTextSize(15f);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        tvName.setSingleLine(true);
        info.addView(tvName);

        TextView tvPack = new TextView(this);
        tvPack.setTextColor(SIG_TEXT);
        tvPack.setTextSize(12.5f);
        tvPack.setSingleLine(true);
        tvPack.setEllipsize(TextUtils.TruncateAt.END);
        gearPackLabels[idx] = tvPack;
        info.addView(tvPack);

        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.leftMargin = dp(10);
        infoLp.rightMargin = dp(8);
        card.addView(info, infoLp);

        // Dedicated Play preview button
        Button btnPlay = makeButton(UiLang.playBtn(ko), 12);
        btnPlay.setBackground(roundRect(CARD_INNER, BORDER, dp(8)));
        btnPlay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectedGearIdx = idx;
                refreshGearSelectionAndPacks();
                int packNum = prefs.getGearPack(gear);
                if (service != null) {
                    packNum = service.preview(gear, packNum);
                }
                tvStatusLine.setText(UiLang.previewPlaying(
                        GEAR_CODES[idx],
                        UiLang.gearName(idx, ko),
                        UiLang.packLabelWithNum(packNum, ko),
                        ko));
            }
        });
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(dp(72), dp(38));
        playLp.rightMargin = dp(6);
        card.addView(btnPlay, playLp);

        // Per-gear ON/OFF toggle
        Button btnToggle = makeButton("", 12);
        btnToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setGearEnabled(gear, !prefs.isGearEnabled(gear));
                updateGearCard(idx);
            }
        });
        gearToggleBtns[idx] = btnToggle;
        card.addView(btnToggle, new LinearLayout.LayoutParams(dp(60), dp(38)));

        return card;
    }

    private LinearLayout buildRightColumn() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        // Top panel: 8 Voice Packs (4 cols x 2 rows)
        LinearLayout packPanel = new LinearLayout(this);
        packPanel.setOrientation(LinearLayout.VERTICAL);
        packPanel.setBackground(roundRect(PANEL, BORDER, dp(12)));
        packPanel.setPadding(dp(14), dp(12), dp(14), dp(12));

        LinearLayout packHeader = new LinearLayout(this);
        packHeader.setOrientation(LinearLayout.HORIZONTAL);
        packHeader.setGravity(Gravity.CENTER_VERTICAL);

        tvEditTitle = new TextView(this);
        tvEditTitle.setTextColor(TEXT);
        tvEditTitle.setTextSize(16f);
        tvEditTitle.setTypeface(Typeface.DEFAULT_BOLD);
        packHeader.addView(tvEditTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        btnRandom = makeButton(UiLang.random(ko), 12);
        btnRandom.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                char gear = GEARS[selectedGearIdx];
                prefs.setGearPack(gear, VoicePrefs.RANDOM_PACK);
                refreshGearSelectionAndPacks();
                if (service == null) return;
                int packNum = service.preview(gear, VoicePrefs.RANDOM_PACK);
                tvStatusLine.setText(UiLang.previewPlaying(
                        GEAR_CODES[selectedGearIdx],
                        UiLang.gearName(selectedGearIdx, ko),
                        UiLang.packLabelWithNum(packNum, ko),
                        ko));
            }
        });
        LinearLayout.LayoutParams rndLp = new LinearLayout.LayoutParams(dp(84), dp(34));
        rndLp.rightMargin = dp(8);
        packHeader.addView(btnRandom, rndLp);

        Button btnApplyAll = makeButton(UiLang.applyAllBtn(ko), 12);
        btnApplyAll.setBackground(roundRect(ACCENT_FILL, ACCENT, dp(8)));
        btnApplyAll.setTextColor(TEXT);
        btnApplyAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                char gear = GEARS[selectedGearIdx];
                int packNum = prefs.getGearPack(gear);
                prefs.setAllGearPacks(packNum);
                refreshAllGearCards();
                tvStatusLine.setText(UiLang.appliedAllStatus(UiLang.packLabelWithNum(packNum, ko), ko));
            }
        });
        packHeader.addView(btnApplyAll, new LinearLayout.LayoutParams(dp(158), dp(34)));

        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phLp.bottomMargin = dp(10);
        packPanel.addView(packHeader, phLp);

        // 2 rows x 4 columns
        for (int row = 0; row < 2; row++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 4; c++) {
                final int packNum = row * 4 + c + 1;
                Button btn = makeButton("", tall ? 12 : 13);
                btn.setGravity(Gravity.CENTER);
                btn.setSingleLine(false);
                btn.setMaxLines(2);
                btn.setPadding(dp(tall ? 2 : 8), dp(6), dp(tall ? 2 : 8), dp(6));
                btn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        char gear = GEARS[selectedGearIdx];
                        prefs.setGearPack(gear, packNum);
                        refreshGearSelectionAndPacks();
                        if (service != null) {
                            service.preview(gear, packNum);
                        }
                        tvStatusLine.setText(UiLang.previewPlaying(
                                GEAR_CODES[selectedGearIdx],
                                UiLang.gearName(selectedGearIdx, ko),
                                UiLang.packLabelWithNum(packNum, ko),
                                ko));
                    }
                });
                packBtns[packNum - 1] = btn;
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
                if (c > 0) bLp.leftMargin = dp(8);
                rowLayout.addView(btn, bLp);
            }
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
            if (row > 0) rLp.topMargin = dp(8);
            packPanel.addView(rowLayout, rLp);
        }

        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        ppLp.bottomMargin = dp(10);
        col.addView(packPanel, ppLp);

        // Bottom panel: App Volume (Attenuation Only) + Status
        LinearLayout volPanel = new LinearLayout(this);
        volPanel.setOrientation(LinearLayout.VERTICAL);
        volPanel.setBackground(roundRect(PANEL, BORDER, dp(12)));
        volPanel.setPadding(dp(14), dp(10), dp(14), dp(10));

        LinearLayout volTop = new LinearLayout(this);
        volTop.setOrientation(LinearLayout.HORIZONTAL);
        volTop.setGravity(Gravity.CENTER_VERTICAL);

        TextView lblVol = new TextView(this);
        lblVol.setText(UiLang.volumeTitle(ko));
        lblVol.setTextColor(TEXT);
        lblVol.setTextSize(13.5f);
        lblVol.setTypeface(Typeface.DEFAULT_BOLD);
        volTop.addView(lblVol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        tvVolValue = new TextView(this);
        tvVolValue.setTextColor(ACCENT);
        tvVolValue.setTextSize(14f);
        tvVolValue.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams vvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vvLp.rightMargin = dp(10);
        volTop.addView(tvVolValue, vvLp);

        int[] presets = {50, 75, 100};
        for (int i = 0; i < presets.length; i++) {
            final int pct = presets[i];
            Button b = makeButton(pct + "%", 11);
            b.setBackground(roundRect(CARD_INNER, BORDER, dp(6)));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setVolumePercent(pct);
                    seekVolume.setProgress(pct);
                    updateVolumeLabel(pct);
                }
            });
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(dp(54), dp(28));
            if (i > 0) pLp.leftMargin = dp(6);
            volTop.addView(b, pLp);
        }
        volPanel.addView(volTop);

        seekVolume = new SeekBar(this);
        seekVolume.setMax(100);
        seekVolume.setProgress(prefs.getVolumePercent());
        seekVolume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                prefs.setVolumePercent(progress);
                updateVolumeLabel(progress);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        LinearLayout.LayoutParams seekLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        seekLp.topMargin = dp(4);
        volPanel.addView(seekVolume, seekLp);

        LinearLayout footerRow = new LinearLayout(this);
        footerRow.setOrientation(LinearLayout.HORIZONTAL);
        footerRow.setGravity(Gravity.CENTER_VERTICAL);

        tvStatusLine = new TextView(this);
        tvStatusLine.setText(UiLang.defaultStatus(ko));
        tvStatusLine.setTextColor(ACCENT);
        tvStatusLine.setTextSize(11.5f);
        tvStatusLine.setSingleLine(true);
        tvStatusLine.setEllipsize(TextUtils.TruncateAt.END);
        footerRow.addView(tvStatusLine, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvVolNote = new TextView(this);
        tvVolNote.setText(UiLang.volumeNote(ko));
        tvVolNote.setTextColor(MUTED);
        tvVolNote.setTextSize(11f);
        tvVolNote.setSingleLine(true);
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        noteLp.leftMargin = dp(10);
        footerRow.addView(tvVolNote, noteLp);

        LinearLayout.LayoutParams ftLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ftLp.topMargin = dp(4);
        volPanel.addView(footerRow, ftLp);

        LinearLayout bottom = new LinearLayout(this);
        if (tall) {
            bottom.setOrientation(LinearLayout.VERTICAL);
            bottom.addView(volPanel);
            bottom.addView(buildReversePanel(), row(ViewGroup.LayoutParams.WRAP_CONTENT, 0f, dp(8)));
        } else {
            bottom.addView(volPanel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams revLp = new LinearLayout.LayoutParams(dp(333), ViewGroup.LayoutParams.MATCH_PARENT);
            revLp.leftMargin = dp(10);
            bottom.addView(buildReversePanel(), revLp);
        }
        col.addView(bottom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return col;
    }

    private View buildReversePanel() {
        LinearLayout panel = pagePanel();
        panel.setPadding(dp(14), dp(8), dp(14), dp(8));
        LinearLayout head = panelHead(panel, UiLang.reverseTitle(ko), label(UiLang.reverseSub(ko), 11f, MUTED));
        Button play = makeButton(UiLang.playBtn(ko), 12);
        play.setBackground(roundRect(CARD_INNER, BORDER, dp(8)));
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (service != null) service.previewChime();
            }
        });
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(dp(72), dp(34));
        playLp.rightMargin = dp(6);
        head.addView(play, playLp);
        btnReverse = makeButton("", 12);
        btnReverse.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setReverseChime(!prefs.isReverseChime());
                toggleLook(btnReverse, prefs.isReverseChime());
                if (service != null) service.updateChime();
            }
        });
        head.addView(btnReverse, new LinearLayout.LayoutParams(dp(60), dp(34)));
        panel.addView(volumeRow("reverse"), row(0, 1f, dp(4)));
        return panel;
    }

    private LinearLayout pagePanel() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        p.setBackground(roundRect(PANEL, BORDER, dp(12)));
        p.setPadding(dp(14), dp(10), dp(14), dp(12));
        return p;
    }

    /** Title and one-line description on the left; the caller adds buttons on the right. */
    private LinearLayout panelHead(LinearLayout panel, String title, TextView sub) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        text.addView(label(title, 16f, TEXT));
        text.addView(sub);
        head.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        panel.addView(head);
        return head;
    }

    private TextView label(String text, float sp, int color) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(color);
        tv.setTextSize(sp);
        if (color == TEXT) tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        return tv;
    }

    private static LinearLayout.LayoutParams row(int height, float weight, int topPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height, weight);
        lp.topMargin = topPx;
        return lp;
    }

    private static LinearLayout.LayoutParams cell(int leftPx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = leftPx;
        return lp;
    }

    private View buildAmbientPage() {
        LinearLayout panel = pagePanel();
        tvAmbStat = label("", 11.5f, MUTED);
        LinearLayout head = panelHead(panel, UiLang.ambTitle(ko), tvAmbStat);

        Button reset = makeButton(UiLang.ambReset(ko), 12);
        reset.setBackground(roundRect(CARD_INNER, BORDER, dp(8)));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.resetColors();
                sendAmbient();
            }
        });
        LinearLayout.LayoutParams resetLp = new LinearLayout.LayoutParams(dp(110), dp(38));
        resetLp.rightMargin = dp(8);
        head.addView(reset, resetLp);

        btnAmb = makeButton("", 12);
        btnAmb.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setAmbient(!prefs.isAmbient());
                sendAmbient();
            }
        });
        head.addView(btnAmb, new LinearLayout.LayoutParams(dp(60), dp(38)));

        LinearLayout gears = new LinearLayout(this);
        for (int i = 0; i < GEARS.length; i++) {
            final int idx = i;
            LinearLayout card = new LinearLayout(this);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setPadding(dp(12), 0, dp(12), 0);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    colorGearIdx = idx;
                    refreshAmbient();
                }
            });
            colorDots[i] = new View(this);
            card.addView(colorDots[i], new LinearLayout.LayoutParams(dp(30), dp(30)));
            TextView name = label(UiLang.gearName(i, ko) + " (" + GEAR_CODES[i] + ")", 14f, TEXT);
            name.setPadding(dp(10), 0, 0, 0);
            card.addView(name);
            colorGearViews[i] = card;
            gears.addView(card, cell(i == 0 ? 0 : dp(8)));
        }
        panel.addView(gears, row(dp(50), 0f, dp(10)));

        for (int r = 0; r < 4; r++) {
            LinearLayout line = new LinearLayout(this);
            for (int c = 0; c < 16; c++) {
                final int rgb = VoicePrefs.PALETTE[r * 16 + c];
                View sw = new View(this);
                sw.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        prefs.setColor(GEARS[colorGearIdx], rgb);
                        sendAmbient();
                        if (service != null && prefs.isAmbient()) service.peekColor(rgb);
                    }
                });
                swatches[r * 16 + c] = sw;
                line.addView(sw, cell(c == 0 ? 0 : dp(5)));
            }
            panel.addView(line, row(0, 1f, dp(r == 0 ? 10 : 5)));
        }
        return panel;
    }

    private void sendAmbient() {
        if (service != null) service.sendAmbient();
        refreshAmbient();
    }

    private void refreshAmbient() {
        if (!hasAmbient) return;
        boolean on = prefs.isAmbient();
        String lamp = service == null ? "wait" : service.getLampStatus();
        boolean usable = !"usm".equals(lamp);
        boolean stuck = "refused".equals(lamp) || "unknown".equals(lamp);
        tvAmbStat.setText(UiLang.ambStatus(on, lamp, ko));
        tabBtns[1].setVisibility(usable ? View.VISIBLE : View.GONE);
        if (!usable && page == 1) showPage(0);
        tvAmbStat.setTextColor(!on ? MUTED : stuck ? AMBER : GREEN);
        toggleLook(btnAmb, on);
        int chosen = prefs.getColor(GEARS[colorGearIdx]);
        for (int i = 0; i < GEARS.length; i++) {
            boolean sel = i == colorGearIdx;
            colorGearViews[i].setBackground(roundRect(sel ? CARD_SELECTED : CARD_INNER, sel ? ACCENT : BORDER, dp(10)));
            int color = 0xFF000000 | prefs.getColor(GEARS[i]);
            colorDots[i].setBackground(roundRect(color, color, dp(15)));
        }
        for (int i = 0; i < swatches.length; i++) {
            int color = 0xFF000000 | VoicePrefs.PALETTE[i];
            GradientDrawable d = roundRect(color, color, dp(7));
            if (VoicePrefs.PALETTE[i] == chosen) d.setStroke(dp(3), chosen == 0xffffff ? ACCENT : Color.WHITE);
            swatches[i].setBackground(d);
        }
    }

    private View buildBeltStartPage() {
        LinearLayout body = new LinearLayout(this);

        LinearLayout belt = pagePanel();
        LinearLayout head = panelHead(belt, UiLang.beltTitle(ko), label(UiLang.beltSub(ko), 11.5f, MUTED));
        btnBelt = makeButton("", 12);
        btnBelt.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setBelt(!prefs.isBelt());
                refreshBeltStart();
            }
        });
        head.addView(btnBelt, new LinearLayout.LayoutParams(dp(60), dp(38)));

        LinearLayout seats = new LinearLayout(this);
        for (int i = 0; i < 2; i++) {
            final boolean passenger = i == 1;
            LinearLayout seat = new LinearLayout(this);
            seat.setGravity(Gravity.CENTER_VERTICAL);
            seat.setPadding(dp(12), 0, dp(10), 0);
            seat.setBackground(roundRect(CARD_INNER, BORDER, dp(10)));
            LinearLayout text = new LinearLayout(this);
            text.setOrientation(LinearLayout.VERTICAL);
            text.addView(label(UiLang.seat(passenger, ko), 13.5f, TEXT));
            text.addView(label(UiLang.seatSub(passenger, ko), 11f, MUTED));
            seat.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            seatBtns[i] = makeButton("", 12);
            seatBtns[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setBeltSeat(passenger, !prefs.isBeltSeat(passenger));
                    refreshBeltStart();
                }
            });
            seat.addView(seatBtns[i], new LinearLayout.LayoutParams(dp(60), dp(38)));
            seats.addView(seat, cell(i == 0 ? 0 : dp(8)));
        }
        belt.addView(seats, row(dp(56), 0f, dp(10)));
        belt.addView(label(UiLang.beltVoice(ko), 13.5f, TEXT), row(ViewGroup.LayoutParams.WRAP_CONTENT, 0f, dp(8)));

        for (int r = 0; r < 2; r++) {
            LinearLayout line = new LinearLayout(this);
            for (int c = 0; c < 3; c++) {
                final int i = r * 3 + c;
                final int pack = VoicePrefs.BELT_PACKS[i];
                beltBtns[i] = choice((i + 1) + ". " + UiLang.packName(pack, ko), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        prefs.setBeltPack(pack);
                        if (service != null) service.previewClip("belt/" + pack);
                        refreshBeltStart();
                    }
                });
                if (tall) beltBtns[i].setTextSize(13f);
                line.addView(beltBtns[i], cell(c == 0 ? 0 : dp(8)));
            }
            belt.addView(line, row(0, 1f, dp(8)));
        }
        belt.addView(volumeRow("belt"), row(dp(28), 0f, dp(10)));
        LinearLayout.LayoutParams beltLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.56f);
        beltLp.rightMargin = dp(12);
        body.addView(belt, beltLp);

        LinearLayout start = pagePanel();
        head = panelHead(start, UiLang.startTitle(ko), label(UiLang.startSub(ko), 11.5f, MUTED));
        btnStart = makeButton("", 12);
        btnStart.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setStart(!prefs.isStart());
                refreshBeltStart();
            }
        });
        head.addView(btnStart, new LinearLayout.LayoutParams(dp(60), dp(38)));
        LinearLayout line = null;
        for (int i = 0; i < startBtns.length; i++) {
            final boolean random = i == VoicePrefs.START_SOUNDS.length;
            final String id = random ? VoicePrefs.RANDOM_START : VoicePrefs.START_SOUNDS[i];
            if (i % 2 == 0) {
                line = new LinearLayout(this);
                start.addView(line, row(0, 1f, dp(i == 0 ? 10 : 8)));
            }
            startBtns[i] = choice(random ? UiLang.random(ko) : Character.toUpperCase(id.charAt(0)) + id.substring(1), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setStartSound(id);
                    if (service != null) service.previewStart();
                    refreshBeltStart();
                }
            });
            line.addView(startBtns[i], cell(i % 2 == 0 ? 0 : dp(8)));
        }
        start.addView(volumeRow("start"), row(dp(28), 0f, dp(10)));
        LinearLayout remote = new LinearLayout(this);
        remote.setGravity(Gravity.CENTER_VERTICAL);
        remote.addView(label(UiLang.startRemote(ko), 13.5f, TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        for (int i = 0; i < 2; i++) {
            final boolean door = i == 0;
            startRemoteBtns[i] = makeButton(UiLang.startRemoteBtn(door, ko), 12);
            startRemoteBtns[i].setSingleLine(true);
            startRemoteBtns[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setStartAtDoor(door);
                    refreshBeltStart();
                }
            });
            remote.addView(startRemoteBtns[i], fixedWidthLp(104, 6));
        }
        start.addView(remote, row(dp(36), 0f, dp(8)));
        LinearLayout delay = new LinearLayout(this);
        delay.setGravity(Gravity.CENTER_VERTICAL);
        delay.addView(label(UiLang.startDelay(ko), 13.5f, TEXT),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        for (int i = 0; i < startDelayBtns.length; i++) {
            final int sec = i;
            startDelayBtns[i] = makeButton(UiLang.startDelayBtn(i, ko), 12);
            startDelayBtns[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setStartDelaySec(sec);
                    refreshBeltStart();
                }
            });
            delay.addView(startDelayBtns[i], fixedWidthLp(56, 6));
        }
        start.addView(delay, row(dp(36), 0f, dp(8)));
        body.addView(start, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.44f));
        return body;
    }

    private View buildSoundPage() {
        LinearLayout panel = pagePanel();
        panelHead(panel, UiLang.soundTitle(ko), label(UiLang.soundSub(ko), 15f, MUTED));

        LinearLayout cards = new LinearLayout(this);
        for (int i = 0; i < soundCards.length; i++) {
            final boolean special = i == 1;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(10), dp(16), dp(12));
            card.addView(label(UiLang.soundName(special, ko), 28f, TEXT));
            TextView desc = label(UiLang.soundDesc(special, ko), 17f, TEXT);
            desc.setTypeface(Typeface.DEFAULT);
            desc.setSingleLine(false);
            desc.setMaxLines(2);
            card.addView(desc, row(0, 1f, dp(6)));
            soundStates[i] = label("", 17f, ACCENT);
            soundStates[i].setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(soundStates[i]);
            card.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setSpecialSound(special);
                    if (service != null) service.previewSound();
                    refreshSound();
                }
            });
            soundCards[i] = card;
            cards.addView(card, cell(i == 0 ? 0 : dp(10)));
        }
        panel.addView(cards, row(0, 1f, dp(8)));

        tvSoundSum = label("", 19f, TEXT);
        tvSoundSum.setGravity(Gravity.CENTER);
        tvSoundSum.setBackground(roundRect(CARD_SELECTED, BORDER, dp(10)));
        panel.addView(tvSoundSum, row(dp(42), 0f, dp(8)));
        panel.addView(label(UiLang.soundNote(ko), 14f, MUTED), row(ViewGroup.LayoutParams.WRAP_CONTENT, 0f, dp(6)));
        return panel;
    }

    private void refreshSound() {
        boolean special = prefs.isSpecialSound();
        for (int i = 0; i < soundCards.length; i++) {
            boolean used = special == (i == 1);
            soundCards[i].setBackground(roundRect(used ? ACCENT_FILL : CARD_INNER, used ? ACCENT : BORDER, dp(10)));
            soundStates[i].setText(used ? UiLang.soundInUse(ko) : UiLang.playBtn(ko));
        }
        tvSoundSum.setText(UiLang.soundSummary(special, !prefs.isSoundPicked(), ko));
    }

    /** One launch limit: its name, the value in large type and a slider with -5 / +5 buttons. */
    private View accelCard(final boolean pedal) {
        final int min = pedal ? VoicePrefs.ACCEL_PEDAL_MIN : VoicePrefs.ACCEL_SPEED_MIN;
        int max = pedal ? 100 : VoicePrefs.ACCEL_SPEED_ANY;
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(8), dp(18), dp(8));
        card.setBackground(roundRect(CARD_INNER, BORDER, dp(12)));

        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(label(UiLang.accelName(pedal, ko), 27f, TEXT));
        for (int i = 0; !pedal && i < accelDirBtns.length; i++) {
            final boolean over = i == 1;
            accelDirBtns[i] = choice(UiLang.accelDir(over, ko), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setAccelOver(over);
                    applyAccel();
                }
            });
            top.addView(accelDirBtns[i], fixedWidthLp(70, i == 0 ? 14 : 7));
            if (tall) accelDirBtns[i].getLayoutParams().height = dp(48);
        }
        TextView value = label("", tall ? 21f : 31f, ACCENT);
        value.setTypeface(Typeface.DEFAULT_BOLD);
        value.setGravity(tall ? Gravity.RIGHT | Gravity.CENTER_VERTICAL : Gravity.RIGHT);
        accelValues[pedal ? 1 : 0] = value;
        top.addView(value, cell(dp(12)));
        top.setBaselineAligned(!tall);
        card.addView(top, row(0, 1f, 0));

        LinearLayout ctl = new LinearLayout(this);
        ctl.setGravity(Gravity.CENTER_VERTICAL);
        final SeekBar bar = new SeekBar(this);
        bar.setMax((max - min) / VoicePrefs.ACCEL_STEP);
        accelBars[pedal ? 1 : 0] = bar;
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) setAccelLimit(pedal, min + progress * VoicePrefs.ACCEL_STEP);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        for (int i = 0; i < 2; i++) {
            final int step = i == 0 ? -VoicePrefs.ACCEL_STEP : VoicePrefs.ACCEL_STEP;
            Button b = makeButton((i == 0 ? "−" : "+") + VoicePrefs.ACCEL_STEP, 24);
            b.setBackground(roundRect(BG, BORDER, dp(8)));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    setAccelLimit(pedal, (pedal ? prefs.getAccelPedal() : prefs.getAccelSpeed()) + step);
                }
            });
            ctl.addView(b, new LinearLayout.LayoutParams(dp(80), ViewGroup.LayoutParams.MATCH_PARENT));
            if (i == 0) ctl.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        card.addView(ctl, row(dp(56), 0f, dp(4)));
        return card;
    }

    private void setAccelLimit(boolean pedal, int v) {
        if (pedal) prefs.setAccelPedal(v);
        else prefs.setAccelSpeed(v);
        applyAccel();
    }

    private void applyAccel() {
        if (service != null) service.sendAccel();
        refreshAccel();
    }

    private View buildAccelPage() {
        LinearLayout panel = pagePanel();
        LinearLayout head = panelHead(panel, UiLang.accelTitle(ko), label(UiLang.accelSub(ko), 15f, MUTED));
        btnAccel = makeButton("", 14);
        btnAccel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                prefs.setAccel(!prefs.isAccel());
                applyAccel();
            }
        });
        head.addView(btnAccel, new LinearLayout.LayoutParams(dp(72), dp(42)));

        LinearLayout cards = new LinearLayout(this);
        cards.addView(accelCard(false), cell(0));
        cards.addView(accelCard(true), cell(dp(12)));
        panel.addView(cards, row(0, 1f, dp(8)));

        tvAccelSum = label("", 21f, TEXT);
        tvAccelSum.setGravity(Gravity.CENTER);
        tvAccelSum.setBackground(roundRect(CARD_SELECTED, BORDER, dp(10)));
        panel.addView(tvAccelSum, row(dp(46), 0f, dp(8)));

        LinearLayout voices = new LinearLayout(this);
        voices.setGravity(Gravity.CENTER_VERTICAL);
        voices.addView(label(UiLang.accelVoiceTitle(ko), 18f, TEXT));
        for (int i = 0; i < accelBtns.length; i++) {
            final int voice = i + 1;
            accelBtns[i] = choice(UiLang.accelVoice(voice), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.setAccelVoice(voice);
                    if (service != null) service.previewClip("accel/" + voice);
                    refreshAccel();
                }
            });
            voices.addView(accelBtns[i], fixedWidthLp(142, i == 0 ? 14 : 8));
        }
        LinearLayout.LayoutParams volLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        volLp.leftMargin = dp(20);
        voices.addView(volumeRow("accel"), volLp);
        panel.addView(voices, row(dp(48), 0f, dp(8)));
        panel.addView(label(UiLang.accelNote(ko), 14f, MUTED), row(ViewGroup.LayoutParams.WRAP_CONTENT, 0f, dp(6)));
        return panel;
    }

    private void refreshAccel() {
        toggleLook(btnAccel, prefs.isAccel());
        int speed = prefs.getAccelSpeed(), pedal = prefs.getAccelPedal();
        boolean over = prefs.isAccelOver();
        for (int i = 0; i < accelDirBtns.length; i++) mark(accelDirBtns[i], over == (i == 1));
        accelValues[0].setText(UiLang.accelValue(false, speed, over, ko));
        accelValues[1].setText(UiLang.accelValue(true, pedal, over, ko));
        accelBars[0].setProgress((speed - VoicePrefs.ACCEL_SPEED_MIN) / VoicePrefs.ACCEL_STEP);
        accelBars[1].setProgress((pedal - VoicePrefs.ACCEL_PEDAL_MIN) / VoicePrefs.ACCEL_STEP);
        tvAccelSum.setText(UiLang.accelSummary(speed, pedal, over, ko));
        for (int i = 0; i < accelBtns.length; i++) mark(accelBtns[i], i + 1 == prefs.getAccelVoice());
    }

    /** @param kind "reverse", "belt", "start" or "accel"; only ever turns that sound down */
    private View volumeRow(final String kind) {
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.addView(label(UiLang.size(ko), 13.5f, TEXT));
        final TextView value = label(prefs.getVolumePercent(kind) + "%", 13.5f, ACCENT);
        value.setGravity(Gravity.RIGHT);
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setProgress(prefs.getVolumePercent(kind));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) prefs.setVolumePercent(kind, progress);
                value.setText(progress + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        line.addView(bar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        line.addView(value, new LinearLayout.LayoutParams(dp(46), ViewGroup.LayoutParams.WRAP_CONTENT));
        return line;
    }

    private Button choice(String text, View.OnClickListener onClick) {
        Button b = makeButton(text, 17);
        b.setSingleLine(true);
        b.setOnClickListener(onClick);
        return b;
    }

    private void refreshBeltStart() {
        toggleLook(btnBelt, prefs.isBelt());
        for (int i = 0; i < 2; i++) toggleLook(seatBtns[i], prefs.isBeltSeat(i == 1));
        for (int i = 0; i < beltBtns.length; i++) mark(beltBtns[i], VoicePrefs.BELT_PACKS[i] == prefs.getBeltPack());
        toggleLook(btnStart, prefs.isStart());
        for (int i = 0; i < startBtns.length; i++) {
            String id = i == VoicePrefs.START_SOUNDS.length ? VoicePrefs.RANDOM_START : VoicePrefs.START_SOUNDS[i];
            mark(startBtns[i], id.equals(prefs.getStartSound()));
        }
        for (int i = 0; i < 2; i++) mark(startRemoteBtns[i], prefs.isStartAtDoor() == (i == 0));
        for (int i = 0; i < startDelayBtns.length; i++) mark(startDelayBtns[i], i == prefs.getStartDelaySec());
    }

    private LinearLayout.LayoutParams fixedWidthLp(int widthDp, int leftDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                dp(widthDp), ViewGroup.LayoutParams.MATCH_PARENT);
        lp.leftMargin = dp(leftDp);
        return lp;
    }

    // ---- State & Refresh ----

    private void refreshAllControls() {
        updateMasterButton();
        updateVolumeLabel(prefs.getVolumePercent());
        refreshAllGearCards();
        refreshGearSelectionAndPacks();
        refreshDaemonState();
        toggleLook(btnReverse, prefs.isReverseChime());
        refreshBeltStart();
        refreshSound();
        refreshAccel();
    }

    private void updateMasterButton() {
        boolean on = prefs.isMasterEnabled();
        btnMaster.setText(on ? UiLang.masterOn(ko) : UiLang.masterOff(ko));
        btnMaster.setBackground(roundRect(on ? GREEN_FILL : RED_FILL, on ? GREEN : RED, dp(8)));
    }

    private void updateVolumeLabel(int pct) {
        tvVolValue.setText(UiLang.volumeLabel(pct, ko));
    }

    private void refreshAllGearCards() {
        for (int i = 0; i < GEARS.length; i++) {
            updateGearCard(i);
        }
    }

    private void updateGearCard(int idx) {
        char gear = GEARS[idx];
        boolean enabled = prefs.isGearEnabled(gear);
        boolean selected = (idx == selectedGearIdx);
        int selectedPack = prefs.getGearPack(gear);

        LinearLayout card = gearCardViews[idx];
        card.setBackground(roundRect(
                selected ? CARD_SELECTED : PANEL,
                selected ? ACCENT : BORDER,
                dp(12)));

        gearPackLabels[idx].setText(UiLang.packLabelWithNum(selectedPack, ko));
        gearPackLabels[idx].setAlpha(enabled ? 1.0f : 0.45f);

        Button toggle = gearToggleBtns[idx];
        toggle.setText(enabled ? UiLang.on(ko) : UiLang.off(ko));
        toggle.setTextColor(enabled ? TEXT : MUTED);
        toggle.setBackground(roundRect(enabled ? GREEN_FILL : BG, enabled ? GREEN : BORDER, dp(8)));
    }

    private void refreshGearSelectionAndPacks() {
        refreshAllGearCards();
        char gear = GEARS[selectedGearIdx];
        int currentPack = prefs.getGearPack(gear);

        tvEditTitle.setText(UiLang.editGearHeader(
                GEAR_CODES[selectedGearIdx],
                UiLang.gearName(selectedGearIdx, ko),
                ko));

        mark(btnRandom, currentPack == VoicePrefs.RANDOM_PACK);
        for (int p = 1; p <= VoicePrefs.PACK_COUNT; p++) {
            Button btn = packBtns[p - 1];
            boolean sel = (p == currentPack);
            String label = (sel ? "▶ " : "") + p + ".\n" + UiLang.packName(p, ko);
            btn.setText(label);
            btn.setTextColor(sel ? TEXT : MUTED);
            btn.setBackground(roundRect(sel ? ACCENT_FILL : CARD_INNER, sel ? ACCENT : BORDER, dp(10)));
        }
    }

    private void refreshDaemonState() {
        refreshAmbient();
        if (!bound || service == null) {
            tvConnBadge.setText(UiLang.connConnecting(ko));
            tvConnBadge.setTextColor(AMBER);
            tvGearBadgeLive.setText(UiLang.gearLabelPrefix(ko) + " : -");
            tvGearBadgeLive.setTextColor(MUTED);
            return;
        }
        boolean connected = service.isDaemonConnected();
        String src = service.getSignalSource();
        String connText = connected ? UiLang.connConnected(ko) : UiLang.connWaiting(ko);
        if (connected && src != null && src.length() > 0) {
            tvConnBadge.setText(connText + " · " + src);
        } else {
            tvConnBadge.setText(connText);
        }
        tvConnBadge.setTextColor(connected ? GREEN : AMBER);

        char g = service.getRawGear();
        int idx = gearIndex(g);
        if (idx >= 0) {
            tvGearBadgeLive.setText(UiLang.gearLabelPrefix(ko) + " : " + GEAR_CODES[idx]
                    + " (" + UiLang.gearName(idx, ko) + ")");
            tvGearBadgeLive.setTextColor(GEAR_COLORS[idx]);
        } else {
            tvGearBadgeLive.setText(UiLang.gearLabelPrefix(ko) + " : " + UiLang.waitingSignal(ko));
            tvGearBadgeLive.setTextColor(MUTED);
        }
    }

    private static int gearIndex(char g) {
        char lc = Character.toLowerCase(g);
        for (int i = 0; i < GEARS.length; i++) {
            if (GEARS[i] == lc) return i;
        }
        return -1;
    }

    // ---- View Helpers ----

    private Button makeButton(String text, int sp) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(TEXT);
        b.setTextSize(sp);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setAllCaps(false);
        b.setPadding(dp(6), 0, dp(6), 0);
        return b;
    }

    private GradientDrawable roundRect(int fill, int stroke, int radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        d.setStroke(dp(1), stroke);
        return d;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
