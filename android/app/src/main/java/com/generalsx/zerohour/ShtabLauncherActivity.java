package com.generalsx.zerohour;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.shape.CornerFamily;
import com.google.android.material.shape.ShapeAppearanceModel;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * ZeroFront "Shtab" style 4-tab launcher for Generalsᵘᶻ v1.7.2-uz.
 * Fixes: portrait lock on return, Setup live refresh, folder validation,
 * multi-mod selection with load order priority, zip/big auto-import,
 * log ON/OFF + clear, Graphics highlight refresh, Skip Intro default ON,
 * editable Update URL, GeneralsOnline button, removed legacy SetupActivity link.
 */
public class ShtabLauncherActivity extends Activity {

    private static final int TAB_SHTAB = 0;
    private static final int TAB_MODLAR = 1;
    private static final int TAB_SOZLAMA = 2;
    private static final int TAB_ALOQA = 3;

    private static final int REQ_PICK_BASE = 401;
    private static final int REQ_PICK_ZH = 402;
    private static final int REQ_PICK_STANDALONE = 403;
    private static final int REQ_IMPORT_ARCHIVE = 404;

    private static final String BOT_URL = "https://t.me/GenerallarBot";
    private static final String UPDATE_FALLBACK_URL = "https://api.github.com/repos/otaxonovuz/GeneralsZH-Android-Port/releases/latest";

    private int currentTab = TAB_SHTAB;
    private String modCategory = "mod";
    private boolean setupMode = false;
    private boolean pendingLaunchAfterRotation = false;

    private LinearLayout root;
    private ScrollView scroll;
    private LinearLayout page;
    private LinearLayout navBar;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private String dataPackStatus = "Tekshirilmoqda...";
    private boolean dataPackInstalling = false;

    private LinearLayout moveBox;
    private TextView moveTitle, movePct, moveMeta;
    private ProgressBar moveBar;

    @Override
    protected void attachBaseContext(Context base) {
        String tag = LocaleHelper.getSavedLanguageTag(base);
        if (tag == null || tag.isEmpty()) {
            LocaleHelper.setSavedLanguageTag(base, "uz");
        }
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.apply(this);
        super.onCreate(savedInstanceState);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        LauncherConfig.ensureLayout();
        JSONObject cfg = LauncherConfig.load(this);
        LogRotator.setEnabled(cfg.optBoolean("logs_enabled", true));
        LogRotator.log("ShtabLauncherActivity started");

        String zh = cfg.optString("zh_path", "");
        String gen = cfg.optString("generals_path", "");
        setupMode = !hasStorageAccess() || (zh.isEmpty() && gen.isEmpty());

        buildShell();
        renderCurrent();
        autoInstallDataPackIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        pendingLaunchAfterRotation = false;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        // Always refresh so Setup step checkmarks update immediately after returning from Settings.
        renderCurrent();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        renderCurrent();
    }

    private int c(int colorRes) { return UiKit.color(this, colorRes); }
    private int dp(int v) { return UiKit.dp(this, v); }

    private void buildShell() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(c(R.color.gzh_background));
        InsetUtil.applySafeInsets(root);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);

        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(14), dp(16), dp(20));
        scroll.addView(page, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        root.addView(scroll, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View line = new View(this);
        line.setBackgroundColor(c(R.color.gzh_outline_variant));
        root.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));

        navBar = new LinearLayout(this);
        navBar.setOrientation(LinearLayout.HORIZONTAL);
        navBar.setBackgroundColor(c(R.color.gzh_background));
        root.addView(navBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

        setContentView(root);
    }

    private void renderCurrent() {
        page.removeAllViews();
        if (setupMode) {
            navBar.setVisibility(View.GONE);
            renderSetup();
        } else {
            navBar.setVisibility(View.VISIBLE);
            renderNav();
            if (currentTab == TAB_SHTAB) renderShtab();
            else if (currentTab == TAB_MODLAR) renderModlar();
            else if (currentTab == TAB_SOZLAMA) renderSozlama();
            else renderAloqa();
        }
    }

    private void renderNav() {
        navBar.removeAllViews();
        addNavItem(TAB_SHTAB, R.drawable.ic_gzh_home, "SHTAB");
        addNavItem(TAB_MODLAR, R.drawable.ic_gzh_folder, "MODLAR");
        addNavItem(TAB_SOZLAMA, R.drawable.ic_gzh_sliders, "SOZLAMA");
        addNavItem(TAB_ALOQA, R.drawable.ic_gzh_globe, "ALOQA");
    }

    private void addNavItem(int tab, int iconRes, String label) {
        boolean active = currentTab == tab;
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setClickable(true);
        item.setFocusable(true);
        item.setOnClickListener(v -> {
            currentTab = tab;
            renderCurrent();
            scroll.post(() -> scroll.scrollTo(0, 0));
        });

        View bar = new View(this);
        bar.setBackgroundColor(active ? c(R.color.gzh_primary) : 0x00000000);
        item.addView(bar, new LinearLayout.LayoutParams(dp(42), dp(2)));

        ImageView iv = new ImageView(this);
        iv.setImageDrawable(ContextCompat.getDrawable(this, iconRes));
        iv.setColorFilter(active ? c(R.color.gzh_primary) : c(R.color.gzh_on_surface_faint));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(22), dp(22));
        ilp.topMargin = dp(10);
        item.addView(iv, ilp);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.06f);
        tv.setTextColor(active ? c(R.color.gzh_primary) : c(R.color.gzh_on_surface_faint));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(4);
        item.addView(tv, tlp);

        navBar.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
    }

    // ================================================================ SHARED UI

    private void addHeader(String kick, String code, String title) {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        TextView k = new TextView(this);
        k.setText(kick);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        k.setTypeface(Typeface.DEFAULT_BOLD);
        k.setLetterSpacing(0.12f);
        k.setTextColor(c(R.color.gzh_on_surface_faint));
        top.addView(k, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView cd = new TextView(this);
        cd.setText(code);
        cd.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        cd.setTypeface(Typeface.MONOSPACE);
        cd.setTextColor(c(R.color.gzh_on_surface_faint));
        top.addView(cd);
        page.addView(top);

        TextView h = new TextView(this);
        h.setText(title);
        h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(c(R.color.gzh_on_surface));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(6);
        hlp.bottomMargin = dp(8);
        page.addView(h, hlp);

        View div = new View(this);
        div.setBackgroundColor(c(R.color.gzh_outline_variant));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        dlp.bottomMargin = dp(12);
        page.addView(div, dlp);
    }

    private LinearLayout cutCard(LinearLayout parent, int strokeColorRes, int topMarginDp) {
        MaterialCardView card = new MaterialCardView(this);
        card.setShapeAppearanceModel(new ShapeAppearanceModel.Builder()
            .setAllCorners(CornerFamily.CUT, dp(14)).build());
        card.setCardElevation(0f);
        card.setCardBackgroundColor(c(R.color.gzh_surface_container));
        card.setStrokeWidth(Math.max(1, dp(1)));
        card.setStrokeColor(c(strokeColorRes));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.addView(inner, new ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
        parent.addView(card, lp);
        return inner;
    }

    private MaterialButton cutBtn(LinearLayout parent, String label, int iconRes, boolean primary, int topMarginDp, Runnable onClick) {
        MaterialButton b = new MaterialButton(this);
        b.setText(label);
        b.setAllCaps(true);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 13.5f : 12f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setLetterSpacing(0.06f);
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setElevation(0f);
        b.setStateListAnimator(null);
        b.setMinHeight(dp(primary ? 48 : 42));
        b.setShapeAppearanceModel(new ShapeAppearanceModel.Builder()
            .setAllCorners(CornerFamily.CUT, dp(8)).build());
        if (iconRes != 0) {
            b.setIcon(ContextCompat.getDrawable(this, iconRes));
            b.setIconSize(dp(18));
            b.setIconPadding(dp(8));
            b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
        }
        if (primary) {
            b.setBackgroundTintList(ColorStateList.valueOf(c(R.color.gzh_primary)));
            b.setTextColor(c(R.color.gzh_on_primary));
            b.setIconTint(ColorStateList.valueOf(c(R.color.gzh_on_primary)));
            b.setStrokeWidth(0);
        } else {
            b.setBackgroundTintList(ColorStateList.valueOf(c(R.color.gzh_background)));
            b.setTextColor(c(R.color.gzh_primary));
            b.setIconTint(ColorStateList.valueOf(c(R.color.gzh_primary)));
            b.setStrokeWidth(Math.max(1, dp(1)));
            b.setStrokeColor(ColorStateList.valueOf(c(R.color.gzh_primary)));
        }
        b.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
        parent.addView(b, lp);
        return b;
    }

    private TextView smallPill(LinearLayout parent, String text, boolean accent, Runnable onClick) {
        TextView pill = new TextView(this);
        pill.setText(text);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        pill.setTypeface(Typeface.MONOSPACE);
        pill.setTextColor(c(accent ? R.color.gzh_primary : R.color.gzh_on_surface_faint));
        pill.setPadding(dp(9), dp(5), dp(9), dp(5));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(c(accent ? R.color.gzh_primary_container : R.color.gzh_background));
        bg.setStroke(Math.max(1, dp(1)), c(accent ? R.color.gzh_primary : R.color.gzh_outline_variant));
        pill.setBackground(bg);
        pill.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(6);
        parent.addView(pill, lp);
        return pill;
    }

    private TextView label(LinearLayout parent, String text, int colorRes, int topMarginDp) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.12f);
        tv.setTextColor(c(colorRes));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topMarginDp);
        parent.addView(tv, lp);
        return tv;
    }

    private void kvFull(LinearLayout parent, String k, String v) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, dp(7), 0, dp(7));

        TextView kt = new TextView(this);
        kt.setText(k);
        kt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        kt.setTypeface(Typeface.DEFAULT_BOLD);
        kt.setLetterSpacing(0.10f);
        kt.setTextColor(c(R.color.gzh_on_surface_faint));
        box.addView(kt);

        TextView vt = new TextView(this);
        vt.setText(v);
        vt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        vt.setTypeface(Typeface.MONOSPACE);
        vt.setTextColor(c(R.color.gzh_on_surface));
        vt.setSingleLine(false);
        vt.setEllipsize(null);
        box.addView(vt);

        parent.addView(box);
        View d = new View(this);
        d.setBackgroundColor(c(R.color.gzh_outline_variant));
        parent.addView(d, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    private void showInfo(String title, String body) {
        new AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(body)
            .setPositiveButton("TUSHUNARLI", null)
            .show();
    }

    private View infoIcon(String title, String body) {
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(ContextCompat.getDrawable(this, R.drawable.ic_gzh_info));
        iv.setColorFilter(c(R.color.gzh_primary));
        iv.setPadding(dp(6), dp(6), dp(6), dp(6));
        iv.setOnClickListener(v -> showInfo(title, body));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(30), dp(30));
        lp.leftMargin = dp(4);
        iv.setLayoutParams(lp);
        return iv;
    }

    private void quickRow(LinearLayout parent, int iconRes, String text, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(48));
        row.setClickable(true);
        row.setOnClickListener(v -> onClick.run());

        ImageView ic = new ImageView(this);
        ic.setImageDrawable(ContextCompat.getDrawable(this, iconRes));
        ic.setColorFilter(c(R.color.gzh_primary));
        row.addView(ic, new LinearLayout.LayoutParams(dp(20), dp(20)));

        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tv.setTextColor(c(R.color.gzh_on_surface));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tlp.leftMargin = dp(12);
        row.addView(tv, tlp);

        ImageView arr = new ImageView(this);
        arr.setImageDrawable(ContextCompat.getDrawable(this, R.drawable.ic_gzh_chevron));
        arr.setColorFilter(c(R.color.gzh_on_surface_faint));
        row.addView(arr, new LinearLayout.LayoutParams(dp(18), dp(18)));

        parent.addView(row);
        View d = new View(this);
        d.setBackgroundColor(c(R.color.gzh_outline_variant));
        parent.addView(d, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    private void segmented(LinearLayout parent, String[] labels, int selectedIdx, java.util.function.IntConsumer onPick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean sel = i == selectedIdx;
            MaterialButton b = new MaterialButton(this);
            b.setText(labels[i]);
            b.setAllCaps(true);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setInsetTop(0);
            b.setInsetBottom(0);
            b.setElevation(0f);
            b.setStateListAnimator(null);
            b.setMinHeight(dp(40));
            b.setPadding(dp(4), dp(4), dp(4), dp(4));
            b.setShapeAppearanceModel(new ShapeAppearanceModel.Builder()
                .setAllCorners(CornerFamily.CUT, dp(8)).build());
            b.setBackgroundTintList(ColorStateList.valueOf(c(sel ? R.color.gzh_primary_container : R.color.gzh_background)));
            b.setTextColor(c(sel ? R.color.gzh_primary : R.color.gzh_on_surface_faint));
            b.setStrokeWidth(Math.max(1, dp(1)));
            b.setStrokeColor(ColorStateList.valueOf(c(sel ? R.color.gzh_primary : R.color.gzh_outline_variant)));
            b.setOnClickListener(v -> onPick.accept(idx));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.leftMargin = dp(6);
            row.addView(b, lp);
        }
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(8);
        parent.addView(row, rlp);
    }

    // ================================================================ TAB 1: SHTAB

    private void renderShtab() {
        JSONObject cfg = LauncherConfig.load(this);
        LauncherConfig.Launch launch = LauncherConfig.plan(cfg);
        boolean isZH = SetupActivity.GAME_ZERO_HOUR.equals(launch.game);
        String standaloneName = launch.standalone == null ? null : launch.standalone.getName();
        List<String> activeMods = LauncherConfig.getActiveMods(this);

        addHeader("GENERALS\u1d58\u1dbb \u00b7 SHTAB", "v1.7.2-uz", "O'yinni boshlash");

        segmented(page, new String[] { "GENERALS", "ZERO HOUR" }, standaloneName != null ? -1 : isZH ? 1 : 0, idx -> {
            LauncherConfig.putString(this, "standalone_path", "");
            LauncherConfig.putString(this, "active_game",
                idx == 0 ? SetupActivity.GAME_GENERALS : SetupActivity.GAME_ZERO_HOUR);
            renderCurrent();
        });

        LinearLayout card = cutCard(page, R.color.gzh_status_ok, 14);
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView st = new TextView(this);
        st.setText("TIZIM HOLATI");
        st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        st.setTypeface(Typeface.DEFAULT_BOLD);
        st.setLetterSpacing(0.12f);
        st.setTextColor(c(R.color.gzh_on_surface_faint));
        top.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = new TextView(this);
        badge.setText(hasStorageAccess() ? "TAYYOR" : "RUXSAT KERAK");
        badge.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setPadding(dp(8), dp(3), dp(8), dp(3));
        badge.setTextColor(c(hasStorageAccess() ? R.color.gzh_status_ok : R.color.gzh_status_warn));
        top.addView(badge);
        card.addView(top);

        String path = launch.gameDir == null ? "Tanlanmagan" : launch.gameDir.getAbsolutePath();
        kvFull(card, "FAOL PAPKA", launch.standalone == null ? path : launch.standalone.getAbsolutePath());
        if (standaloneName != null) {
            kvFull(card, "ALOHIDA MOD", standaloneName + " (zh-mods qo'llanmaydi)");
        } else if (!isZH) {
            kvFull(card, "MODLAR", "zh-mods faqat Zero Hour uchun");
        } else {
            kvFull(card, "TANLANGAN MODLAR (" + activeMods.size() + ")",
                activeMods.isEmpty() ? "Standart (mod tanlanmagan)" : TextUtils.join("  →  ", activeMods));
        }
        kvFull(card, "DATA PACK", dataPackStatus);
        kvFull(card, "ILOVA / O'YIN TILI",
            cfg.optString("app_lang", "uz").toUpperCase() + " / " + cfg.optString("game_lang", "uzbek").toUpperCase());

        cutBtn(card, standaloneName != null ? standaloneName + " NI BOSHLASH"
                : isZH ? "ZERO HOURNI BOSHLASH" : "GENERALS NI BOSHLASH",
            R.drawable.ic_gzh_play, true, 12, this::launchSelectedGame);
        cutBtn(card, "MOD TANLASH (" + activeMods.size() + " FAOL)", R.drawable.ic_gzh_folder, false, 8, () -> {
            currentTab = TAB_MODLAR;
            renderCurrent();
        });
        String account = GeneralsOnlineActivity.getSignedInDisplayName(this);
        cutBtn(card, account == null ? "AKKAUNTGA KIRISH (LOGIN)" : "AKKAUNT: " + account,
            R.drawable.ic_gzh_account, false, 8, () -> {
                try {
                    startActivity(new Intent(this, GeneralsOnlineActivity.class));
                } catch (Exception e) {
                    LogRotator.log("GeneralsOnline open failed: " + e.getMessage());
                    toast("Onlayn oynani ochishda xato: " + e.getMessage());
                }
            });

        label(page, "TEZKOR AMALLAR", R.color.gzh_on_surface_faint, 16);
        quickRow(page, R.drawable.ic_gzh_sliders, "VPN IP va Options.ini sozlash", () -> {
            currentTab = TAB_SOZLAMA; renderCurrent();
        });
        quickRow(page, R.drawable.ic_gzh_folder, "Ruxsatlar va papkani ko'chirish (Setup)", () -> {
            setupMode = true; renderCurrent();
        });
        quickRow(page, R.drawable.ic_gzh_download, "100126_QFE6A ni yangilash / tekshirish", this::forceInstallDataPack);
    }

    // ================================================================ TAB 2: MODLAR

    private void renderModlar() {
        List<String> active = LauncherConfig.getActiveMods(this);
        addHeader("GENERALS\u1d58\u1dbb \u00b7 ZH-MODS", active.size() + " FAOL", "Modlar va xaritalar");

        cutBtn(page, "+ ARXIV IMPORT (.ZIP / .BIG)", R.drawable.ic_gzh_download, true, 0, () -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_IMPORT_ARCHIVE);
        });

        // Active load order priority card (↑ / ↓)
        if (!active.isEmpty()) {
            label(page, "YUKLANISH TARTIBI (YUQORIDAGI USTUN)", R.color.gzh_primary, 12);
            LinearLayout prioCard = cutCard(page, R.color.gzh_primary, 6);
            for (int i = 0; i < active.size(); i++) {
                final int idx = i;
                String name = active.get(i);
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setMinimumHeight(dp(40));

                TextView tv = new TextView(this);
                tv.setText((i + 1) + ". " + name);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setTextColor(c(R.color.gzh_on_surface));
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (i > 0) {
                    smallPill(row, "↑", true, () -> {
                        String tmp = active.get(idx - 1);
                        active.set(idx - 1, active.get(idx));
                        active.set(idx, tmp);
                        LauncherConfig.setActiveMods(this, active);
                        renderCurrent();
                    });
                }
                if (i < active.size() - 1) {
                    smallPill(row, "↓", false, () -> {
                        String tmp = active.get(idx + 1);
                        active.set(idx + 1, active.get(idx));
                        active.set(idx, tmp);
                        LauncherConfig.setActiveMods(this, active);
                        renderCurrent();
                    });
                }
                smallPill(row, "×", false, () -> {
                    active.remove(idx);
                    LauncherConfig.setActiveMods(this, active);
                    renderCurrent();
                });
                prioCard.addView(row);
            }
        }

        String[] cats = { "mod", "standalone", "map", "audio" };
        String[] labels = { "MODLAR", "ALOHIDA", "XARITA", "OVOZ" };
        int sel = Math.max(0, Arrays.asList(cats).indexOf(modCategory));
        segmented(page, labels, sel, idx -> { modCategory = cats[idx]; renderCurrent(); });

        List<File> items = collectModItems(modCategory);
        if (items.isEmpty()) {
            LinearLayout empty = cutCard(page, R.color.gzh_outline_variant, 12);
            TextView tv = new TextView(this);
            tv.setText("Bu bo'limda fayl yo'q.\nManzil: /storage/emulated/0/Generals/zh-mods/");
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            tv.setTextColor(c(R.color.gzh_on_surface_faint));
            empty.addView(tv);
        } else {
            for (int i = 0; i < items.size(); i++) {
                File dir = items.get(i);
                boolean standaloneTab = "standalone".equals(modCategory);
                boolean isOn = standaloneTab
                    ? dir.getAbsolutePath().equals(LauncherConfig.load(this).optString("standalone_path", ""))
                    : active.contains(dir.getName());
                LinearLayout row = cutCard(page, isOn ? R.color.gzh_primary : R.color.gzh_outline_variant, 8);
                LinearLayout top = new LinearLayout(this);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);

                TextView nm = new TextView(this);
                nm.setText((isOn ? "✓ " : "") + dir.getName());
                nm.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                nm.setTypeface(Typeface.DEFAULT_BOLD);
                nm.setTextColor(c(isOn ? R.color.gzh_primary : R.color.gzh_on_surface));
                top.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                if (!"standalone".equals(modCategory)) {
                    smallPill(top, isOn ? "O'CHIRISH" : "QO'SHISH", isOn, () -> {
                        if (isOn) active.remove(dir.getName());
                        else active.add(dir.getName());
                        LauncherConfig.setActiveMods(this, active);
                        renderCurrent();
                    });
                } else {
                    smallPill(top, isOn ? "BEKOR QILISH" : "TANLASH", isOn, () -> selectStandalone(isOn ? null : dir));
                }
                row.addView(top);

                TextView p = new TextView(this);
                p.setText(dir.getAbsolutePath());
                p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                p.setTypeface(Typeface.MONOSPACE);
                p.setTextColor(c(R.color.gzh_on_surface_faint));
                p.setSingleLine(false);
                row.addView(p);
                row.setOnClickListener(v -> showModDossier(dir));
            }
        }
        cutBtn(page, "@GENERALLARBOT DAN YUKLASH", R.drawable.ic_gzh_globe, false, 14, () -> openUrl(BOT_URL));
    }

    /** Standalone mods have their own key: zh_path and generals_path stay as they are. */
    private void selectStandalone(File dir) {
        if (dir == null) {
            LauncherConfig.putString(this, "standalone_path", "");
            renderCurrent();
            return;
        }
        JSONObject cfg = LauncherConfig.load(this);
        try { cfg.put("standalone_path", dir.getAbsolutePath()); } catch (Exception ignored) {}
        LauncherConfig.Launch launch = LauncherConfig.plan(cfg);
        if (launch.gameDir == null) {
            showInfo("Alohida mod", "Bu papka to'liq o'yin emas (INIZH.big / INI.big yo'q). Avval Zero Hour papkasini tanlang.");
            return;
        }
        try { cfg.put("active_game", launch.game); } catch (Exception ignored) {}
        LauncherConfig.save(this, cfg);
        toast("Tanlandi: " + dir.getName());
        currentTab = TAB_SHTAB;
        renderCurrent();
    }

    private List<File> collectModItems(String cat) {
        List<File> out = new ArrayList<>();
        if ("standalone".equals(cat)) {
            addSubDirs(LauncherConfig.standaloneDir(), out, null);
            return out;
        }
        List<File> roots = new ArrayList<>();
        File m1 = LauncherConfig.modsDir();
        if (m1 != null) roots.add(m1);
        JSONObject cfg = LauncherConfig.load(this);
        File m2 = LauncherConfig.findLegacyModsDir(cfg.optString("zh_path", ""));
        if (m2 != null && !m2.equals(m1)) roots.add(m2);

        for (File root : roots) {
            addSubDirs(root, out, name -> {
                if (name.startsWith(".")) return false;
                String low = name.toLowerCase();
                if ("map".equals(cat)) return low.startsWith("maps_");
                if ("audio".equals(cat)) return low.contains("voice") || low.contains("audio");
                return !low.startsWith("maps_") && !low.contains("voice") && !low.contains("audio");
            });
        }
        out.sort(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    private void addSubDirs(File root, List<File> out, java.util.function.Predicate<String> filter) {
        if (root == null || !root.isDirectory()) return;
        File[] list = root.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (!f.isDirectory()) continue;
            if (filter == null || filter.test(f.getName())) out.add(f);
        }
    }

    private void showModDossier(File dir) {
        File[] files = dir.listFiles();
        StringBuilder sb = new StringBuilder();
        sb.append("Manzil:\n").append(dir.getAbsolutePath()).append("\n\nFayllar:\n");
        if (files != null && files.length > 0) {
            for (File f : files) sb.append("• ").append(f.getName()).append("\n");
        } else {
            sb.append("(Bo'sh papka)");
        }
        new AlertDialog.Builder(this)
            .setTitle(dir.getName())
            .setMessage(sb.toString())
            .setPositiveButton("SHTABGA O'TISH", (d, w) -> { currentTab = TAB_SHTAB; renderCurrent(); })
            .setNegativeButton("YOPISH", null)
            .show();
    }

    // ================================================================ TAB 3: SOZLAMA

    private void renderSozlama() {
        JSONObject cfg = LauncherConfig.load(this);
        boolean isZH = SetupActivity.GAME_ZERO_HOUR.equals(cfg.optString("active_game", SetupActivity.GAME_ZERO_HOUR));
        Map<String, String> ini = OptionsIniHelper.read(isZH);

        addHeader("GENERALS\u1d58\u1dbb \u00b7 SOZLAMA", "OPTIONS.INI", "Sozlamalar va asboblar");

        // 1. Themes (4)
        label(page, "MAVZU (4 TA)", R.color.gzh_primary, 4);
        LinearLayout thCard = cutCard(page, R.color.gzh_outline_variant, 6);
        int curMode = ThemeHelper.getMode(this);
        int thIdx = curMode == ThemeHelper.STANDARD ? 0 : curMode == ThemeHelper.DAY ? 1 : curMode == ThemeHelper.NAVY ? 2 : 3;
        segmented(thCard, new String[] { "SHTAB", "OQ", "KULRANG", "TIZIM" }, thIdx, idx -> {
            int mode = idx == 0 ? ThemeHelper.STANDARD : idx == 1 ? ThemeHelper.DAY : idx == 2 ? ThemeHelper.NAVY : ThemeHelper.SYSTEM;
            ThemeHelper.setMode(this, mode);
            LauncherConfig.putInt(this, "theme", mode);
            recreate();
        });

        // 2. Two separate languages (App + Game, ONLY uz/ru/en)
        label(page, "TILLAR (APK ICHIDA)", R.color.gzh_primary, 14);
        LinearLayout langCard = cutCard(page, R.color.gzh_outline_variant, 6);
        String appLang = cfg.optString("app_lang", "uz");
        int appIdx = "ru".equals(appLang) ? 1 : "en".equals(appLang) ? 2 : 0;
        addTitleWithInfo(langCard, "Ilova tili", "Launcher menyulari va tugmalari tili (faqat UZB, RUS, ENG).");
        segmented(langCard, new String[] { "UZB", "RUS", "ENG" }, appIdx, idx -> {
            String tag = idx == 1 ? "ru" : idx == 2 ? "en" : "uz";
            LocaleHelper.setSavedLanguageTag(this, tag);
            LauncherConfig.putString(this, "app_lang", tag);
            recreate();
        });

        String gameLang = cfg.optString("game_lang", "uzbek");
        int gIdx = "russian".equals(gameLang) ? 1 : "english".equals(gameLang) ? 2 : 0;
        addTitleWithInfo(langCard, "O'yin tili", "O'yin ichidagi matn va yozuvlar tili.");
        segmented(langCard, new String[] { "UZB", "RUS", "ENG" }, gIdx, idx -> {
            String tok = idx == 1 ? "russian" : idx == 2 ? "english" : "uzbek";
            LocaleHelper.setGameTextToken(this, tok);
            LauncherConfig.putString(this, "game_lang", tok);
            toast("O'yin tili: " + tok.toUpperCase());
            renderCurrent();
        });

        // 3. Network / VPN
        label(page, "TARMOQ / VPN (OPTIONS.INI)", R.color.gzh_primary, 14);
        LinearLayout netCard = cutCard(page, R.color.gzh_outline_variant, 6);
        String curIp = ini.getOrDefault("IPAddress", OptionsIniHelper.preferredVpnIp());
        addSettingBtnRow(netCard, "VPN IP (IPAddress)",
            "Tailscale (100.x), ZeroTier yoki Wi-Fi IP ni o'yinga kirmasdan Options.ini ga yozadi.",
            curIp.isEmpty() ? "TANLASH" : curIp, () -> pickVpnIpDialog(isZH));

        boolean sendDelay = "yes".equalsIgnoreCase(ini.getOrDefault("SendDelay", "yes"));
        addSettingBtnRow(netCard, "SendDelay (VPN)",
            "VPN orqali multiplayer barqarorligi uchun kichik kechikish.",
            sendDelay ? "YONIQ" : "O'CHIQ", () -> {
                Map<String, String> u = new LinkedHashMap<>();
                u.put("SendDelay", sendDelay ? "no" : "yes");
                OptionsIniHelper.write(isZH, u);
                renderCurrent();
            });

        // 4. Graphics & Audio
        label(page, "GRAFIKA VA OVOZ (OPTIONS.INI)", R.color.gzh_primary, 14);
        LinearLayout gfxCard = cutCard(page, R.color.gzh_outline_variant, 6);
        String lod = ini.getOrDefault("IdealStaticGameLOD", "Medium");
        int lodIdx = "Low".equalsIgnoreCase(lod) ? 0 : "High".equalsIgnoreCase(lod) ? 2 : 1;
        addTitleWithInfo(gfxCard, "Grafika sifati", "Options.ini dagi IdealStaticGameLOD qiymatini o'zgartiradi.");
        segmented(gfxCard, new String[] { "PAST", "O'RTA", "YUQORI" }, lodIdx, idx -> {
            Map<String, String> u = new LinkedHashMap<>();
            u.put("IdealStaticGameLOD", idx == 0 ? "Low" : idx == 2 ? "High" : "Medium");
            OptionsIniHelper.write(isZH, u);
            toast("Grafika saqlandi");
            renderCurrent();
        });

        boolean skipIntro = cfg.optBoolean("skip_intro", true);
        addSettingBtnRow(gfxCard, "Kirish videosini o'tkazish",
            "O'yin ochilgandagi intro videoni avtomatik o'tkazib yuboradi (standart yoniq).",
            skipIntro ? "YONIQ" : "O'CHIQ", () -> {
                LauncherConfig.putBoolean(this, "skip_intro", !skipIntro);
                renderCurrent();
            });

        addSeekRow(gfxCard, "Effektlar (SFX)", parsePct(ini.get("SFXVolume"), 75), val -> {
            Map<String, String> u = new LinkedHashMap<>();
            u.put("SFXVolume", String.valueOf(val));
            OptionsIniHelper.write(isZH, u);
        });
        addSeekRow(gfxCard, "Unit ovozlari", parsePct(ini.get("VoiceVolume"), 90), val -> {
            Map<String, String> u = new LinkedHashMap<>();
            u.put("VoiceVolume", String.valueOf(val));
            OptionsIniHelper.write(isZH, u);
        });
        addSeekRow(gfxCard, "Musiqa", parsePct(ini.get("MusicVolume"), 40), val -> {
            Map<String, String> u = new LinkedHashMap<>();
            u.put("MusicVolume", String.valueOf(val));
            OptionsIniHelper.write(isZH, u);
        });

        // 5. Logs & Update URL
        label(page, "LOGLAR VA YANGILANISH", R.color.gzh_primary, 14);
        LinearLayout toolCard = cutCard(page, R.color.gzh_outline_variant, 6);
        boolean logsOn = cfg.optBoolean("logs_enabled", true);
        addSettingBtnRow(toolCard, "Log yozish (ON / OFF)",
            "Generals/Logs/ ichida 1.5 MB dan 3 bo'lakka bo'linib yoziladi.",
            logsOn ? "YONIQ" : "O'CHIQ", () -> {
                boolean next = !logsOn;
                LogRotator.setEnabled(next);
                LauncherConfig.putBoolean(this, "logs_enabled", next);
                renderCurrent();
            });
        addSettingBtnRow(toolCard, "Loglar (" + LogRotator.summary() + ")",
            "Barcha log_1/2/3.txt fayllarni o'chiradi.",
            "TOZALASH", () -> {
                int n = LogRotator.clearAll();
                toast(n + " ta log fayli tozalandi");
                renderCurrent();
            });
        addSettingBtnRow(toolCard, "Yangilanish URL",
            cfg.optString("update_url", LauncherConfig.DEFAULT_UPDATE_URL),
            "O'ZGARTIRISH", this::editUpdateUrlDialog);
        addSettingBtnRow(toolCard, "Yangilanish tekshirish",
            "Avval server URL dan tekshiradi, ishlamasa GitHub Releases ga o'tadi.",
            "TEKSHIRISH", this::checkUpdate);
        quickRow(toolCard, R.drawable.ic_gzh_terminal, "Tarmoq diagnostikasi",
            () -> startActivity(new Intent(this, NetworkDiagnosticsActivity.class)));
        quickRow(toolCard, R.drawable.ic_gzh_check, "Replay tekshiruvi (DESYNC)",
            () -> startActivity(new Intent(this, ReplayCheckActivity.class)));
    }

    private void editUpdateUrlDialog() {
        JSONObject cfg = LauncherConfig.load(this);
        EditText et = new EditText(this);
        et.setText(cfg.optString("update_url", LauncherConfig.DEFAULT_UPDATE_URL));
        et.setSingleLine(true);
        new AlertDialog.Builder(this)
            .setTitle("Yangilanish URL")
            .setView(et)
            .setPositiveButton("SAQLASH", (d, w) -> {
                String u = et.getText().toString().trim();
                if (u.isEmpty()) u = LauncherConfig.DEFAULT_UPDATE_URL;
                LauncherConfig.putString(this, "update_url", u);
                toast("URL saqlandi");
                renderCurrent();
            })
            .setNegativeButton("BEKOR", null)
            .show();
    }

    private int parsePct(String s, int def) {
        try { return Math.max(0, Math.min(100, (int) Float.parseFloat(s))); } catch (Exception e) { return def; }
    }

    private void addTitleWithInfo(LinearLayout parent, String title, String infoText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        tv.setTextColor(c(R.color.gzh_on_surface));
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(infoIcon(title, infoText));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(8);
        parent.addView(row, lp);
    }

    private void addSettingBtnRow(LinearLayout parent, String title, String infoText, String action, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(46));

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setTextColor(c(R.color.gzh_on_surface));
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(infoIcon(title, infoText));
        smallPill(row, action, true, onClick);

        parent.addView(row);
        View d = new View(this);
        d.setBackgroundColor(c(R.color.gzh_outline_variant));
        parent.addView(d, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
    }

    private void addSeekRow(LinearLayout parent, String title, int initial, java.util.function.IntConsumer onStop) {
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        tv.setTextColor(c(R.color.gzh_on_surface));
        top.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView val = new TextView(this);
        val.setText(initial + "%");
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        val.setTypeface(Typeface.MONOSPACE);
        val.setTextColor(c(R.color.gzh_primary));
        top.addView(val);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = dp(8);
        parent.addView(top, tlp);

        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(initial);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) { val.setText(p + "%"); }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { onStop.accept(seekBar.getProgress()); }
        });
        parent.addView(sb);
    }

    private void pickVpnIpDialog(boolean isZH) {
        List<OptionsIniHelper.NetIp> ips = OptionsIniHelper.listLocalIps();
        if (ips.isEmpty()) {
            toast("Aktiv tarmoq IP topilmadi");
            return;
        }
        String[] labels = new String[ips.size()];
        for (int i = 0; i < ips.size(); i++) {
            labels[i] = ips.get(i).ip + "  (" + ips.get(i).label + ")";
        }
        new AlertDialog.Builder(this)
            .setTitle("VPN / Tarmoq IP tanlash")
            .setItems(labels, (d, which) -> {
                String ip = ips.get(which).ip;
                Map<String, String> u = new LinkedHashMap<>();
                u.put("IPAddress", ip);
                u.put("GameSpyIPAddress", ip);
                OptionsIniHelper.write(isZH, u);
                LauncherConfig.putString(this, "vpn_ip", ip);
                toast("Options.ini ga yozildi: " + ip);
                renderCurrent();
            })
            .setNegativeButton("BEKOR", null)
            .show();
    }

    // ================================================================ TAB 4: ALOQA

    private void renderAloqa() {
        addHeader("GENERALS\u1d58\u1dbb \u00b7 ALOQA", "COMMS", "Yordam va onlayn aloqa");

        String ip = OptionsIniHelper.preferredVpnIp();
        LinearLayout ipCard = cutCard(page, R.color.gzh_primary, 4);
        label(ipCard, "SIZNING VPN IP", R.color.gzh_on_surface_faint, 0);
        TextView ipv = new TextView(this);
        ipv.setText(ip.isEmpty() ? "VPN ulanmagan" : ip);
        ipv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f);
        ipv.setTypeface(Typeface.MONOSPACE);
        ipv.setTextColor(c(R.color.gzh_on_surface));
        ipCard.addView(ipv);
        cutBtn(ipCard, "IP DAN NUSXA OLISH", R.drawable.ic_gzh_copy, false, 8, () -> {
            if (ip.isEmpty()) { toast("IP yo'q"); return; }
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("VPN IP", ip));
            toast("Nusxa olindi: " + ip);
        });

        label(page, "MANZILLAR", R.color.gzh_on_surface_faint, 14);
        quickRow(page, R.drawable.ic_gzh_download, "@GenerallarBot — modlar va APK", () -> openUrl(BOT_URL));
        quickRow(page, R.drawable.ic_gzh_globe, "O'zbekiston Generals guruhi", () -> openUrl(BOT_URL));
        quickRow(page, R.drawable.ic_gzh_info, "otaxonov.uz — yangilanishlar", () -> openUrl("https://otaxonov.uz"));

        label(page, "KO'P SO'RALADIGAN SAVOLLAR (FAQ)", R.color.gzh_on_surface_faint, 16);
        addFaq("Nega frame 105 da DESYNC beradi?",
            "Hamma o'yinchida 100126_QFE6A (CRC OFF) bir xil bo'lishi kerak. Ilova uni avtomatik o'rnatadi.");
        addFaq("Tailscale da IP yozmasdan qanday o'ynaymiz?",
            "/storage/emulated/0/Generals/vpn_peers.txt fayliga sheriklar IP'larini yozsangiz LAN Lobby avtomatik topadi.");
        addFaq("Modlar va loglar qayerda saqlanadi?",
            "/storage/emulated/0/Generals/zh-mods/\n/storage/emulated/0/Generals/Logs/");

        TextView foot = new TextView(this);
        foot.setText("Generals\u1d58\u1dbb v1.7.2-uz\n/storage/emulated/0/Generals/launcher_config.json");
        foot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        foot.setTypeface(Typeface.MONOSPACE);
        foot.setGravity(Gravity.CENTER);
        foot.setTextColor(c(R.color.gzh_on_surface_faint));
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(20);
        page.addView(foot, flp);
    }

    private void addFaq(String q, String a) {
        LinearLayout card = cutCard(page, R.color.gzh_outline_variant, 8);
        TextView qt = new TextView(this);
        qt.setText(q);
        qt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        qt.setTypeface(Typeface.DEFAULT_BOLD);
        qt.setTextColor(c(R.color.gzh_on_surface));
        card.addView(qt);

        TextView at = new TextView(this);
        at.setText(a);
        at.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        at.setTextColor(c(R.color.gzh_on_surface_variant));
        at.setVisibility(View.GONE);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(6);
        card.addView(at, alp);

        card.setOnClickListener(v -> at.setVisibility(at.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE));
    }

    // ================================================================ 6-STEP SETUP

    private void renderSetup() {
        JSONObject cfg = LauncherConfig.load(this);
        boolean stOk = hasStorageAccess();
        String basePath = cfg.optString("generals_path", "");
        String zhPath = cfg.optString("zh_path", "");
        boolean baseOk = !basePath.isEmpty() && LauncherConfig.isBaseGeneralsDir(new File(basePath));
        boolean zhOk = !zhPath.isEmpty() && LauncherConfig.isZeroHourDir(new File(zhPath));

        addHeader("GENERALS\u1d58\u1dbb \u00b7 SETUP", "QADAM 01/06", "O'yinni sozlab olamiz");

        moveBox = cutCard(page, R.color.gzh_primary, 0);
        moveBox.setVisibility(View.GONE);
        LinearLayout mt = new LinearLayout(this);
        mt.setOrientation(LinearLayout.HORIZONTAL);
        moveTitle = new TextView(this);
        moveTitle.setText("Ko'chirilmoqda...");
        moveTitle.setTextColor(c(R.color.gzh_primary));
        moveTitle.setTypeface(Typeface.DEFAULT_BOLD);
        mt.addView(moveTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        movePct = new TextView(this);
        movePct.setText("0%");
        movePct.setTextColor(c(R.color.gzh_primary));
        movePct.setTypeface(Typeface.MONOSPACE);
        mt.addView(movePct);
        moveBox.addView(mt);

        moveBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        moveBar.setMax(100);
        moveBar.setProgressTintList(ColorStateList.valueOf(c(R.color.gzh_primary)));
        moveBox.addView(moveBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12)));

        moveMeta = new TextView(this);
        moveMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
        moveMeta.setTypeface(Typeface.MONOSPACE);
        moveMeta.setTextColor(c(R.color.gzh_on_surface_faint));
        moveBox.addView(moveMeta);

        addSetupStep("1. Fayllarga ruxsat", stOk ? "Ruxsat berilgan" : "MANAGE_EXTERNAL_STORAGE ruxsati kerak.",
            stOk, "RUXSAT BERISH", this::requestStorageAccess);

        addSetupStep("2. Asl Generals papkasi (Base_Generals)",
            baseOk ? basePath : "Ichida Terrain.big / Textures.big bo'lishi shart.",
            baseOk, "TANLASH VA KO'CHIRISH", () -> openPicker(REQ_PICK_BASE));

        addSetupStep("3. Zero Hour papkasi (Game_ZeroHour)",
            zhOk ? zhPath : "Ichida INIZH.big bo'lishi shart.",
            zhOk, "ZERO HOUR TANLASH", () -> openPicker(REQ_PICK_ZH));

        boolean batOk = isBatteryIgnored();
        addSetupStep("4. Batareya tejashni o'chirish",
            batOk ? "O'chirilgan (auto-login & VPN barqaror)" : "Brauzer auto-login va VPN fonda uzilmasligi uchun.",
            batOk, "O'CHIRISH", this::requestBatteryExemption);

        boolean notifOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
            || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
        addSetupStep("5. Bildirishnomalar (ixtiyoriy)",
            notifOk ? "Ruxsat berilgan" : "Android 13+ da yuklash va yangilanish xabarlari uchun.",
            notifOk, "RUXSAT BERISH", () -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestPermissions(new String[] { "android.permission.POST_NOTIFICATIONS" }, 501);
                }
            });

        boolean apkOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || getPackageManager().canRequestPackageInstalls();
        addSetupStep("6. APK yangilash ruxsati (ixtiyoriy)",
            apkOk ? "Ruxsat berilgan" : "Ilova ichidan yangi versiyani o'rnatish uchun.",
            apkOk, "RUXSAT BERISH", () -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + getPackageName())));
                    } catch (Exception ignored) { toast("Sozlamalardan ruxsat bering"); }
                }
            });

        cutBtn(page, "ALOHIDA MOD QO'SHISH (IRAQWAR / RELOADEDFIRE)", R.drawable.ic_gzh_folder, false, 10,
            () -> openPicker(REQ_PICK_STANDALONE));

        cutBtn(page, "SHTABGA O'TISH", R.drawable.ic_gzh_play, stOk && (zhOk || baseOk), 16, () -> {
            setupMode = false;
            renderCurrent();
        });
    }

    private void addSetupStep(String title, String desc, boolean ok, String btnLabel, Runnable onClick) {
        LinearLayout card = cutCard(page, ok ? R.color.gzh_status_ok : R.color.gzh_outline_variant, 10);
        TextView t = new TextView(this);
        t.setText((ok ? "✓  " : "") + title);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(c(ok ? R.color.gzh_status_ok : R.color.gzh_on_surface));
        card.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        d.setTypeface(ok ? Typeface.MONOSPACE : Typeface.DEFAULT);
        d.setTextColor(c(R.color.gzh_on_surface_faint));
        d.setSingleLine(false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(4);
        card.addView(d, dlp);

        if (!ok) cutBtn(card, btnLabel, 0, true, 8, onClick);
    }

    // ================================================================ HELPERS

    private boolean hasStorageAccess() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager();
    }

    private void requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:" + getPackageName())));
            } catch (Exception e) {
                startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION));
            }
        }
    }

    private boolean isBatteryIgnored() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm == null || pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private void requestBatteryExemption() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) { toast("Sozlamalardan batareya tejashni o'chiring"); }
    }

    private void openPicker(int reqCode) {
        startActivityForResult(new Intent(this, FolderPickerActivity.class), reqCode);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null) return;

        if (req == REQ_IMPORT_ARCHIVE) {
            Uri uri = data.getData();
            if (uri != null) importArchiveAsync(uri);
            return;
        }

        String picked = data.getStringExtra(FolderPickerActivity.EXTRA_SELECTED_PATH);
        if (TextUtils.isEmpty(picked)) return;
        File src = new File(picked);
        if (!src.isDirectory()) return;

        // Validate folder type so Base_Generals and Game_ZeroHour never get swapped!
        if (req == REQ_PICK_BASE) {
            if (!LauncherConfig.isBaseGeneralsDir(src)) {
                showInfo("Noto'g'ri papka", "Bu papkada Terrain.big yoki Textures.big topilmadi.\nZero Hour papkasini emas, Asl Generals papkasini tanlang!");
                return;
            }
            moveFolderWithProgress(src, new File(LauncherConfig.rootDir(), LauncherConfig.BASE_GENERALS_DIR), "generals_path", false);
        } else if (req == REQ_PICK_ZH) {
            if (!LauncherConfig.isZeroHourDir(src)) {
                showInfo("Noto'g'ri papka", "Bu papkada INIZH.big topilmadi.\nAsl Generals emas, Zero Hour papkasini tanlang!");
                return;
            }
            moveFolderWithProgress(src, new File(LauncherConfig.rootDir(), LauncherConfig.GAME_ZH_DIR), "zh_path", false);
        } else if (req == REQ_PICK_STANDALONE) {
            // Standalone mods go to Game_Standalone/ WITHOUT overwriting base generals_path or zh_path!
            moveFolderWithProgress(src, new File(LauncherConfig.standaloneDir(), src.getName()), null, true);
        }
    }

    private void importArchiveAsync(Uri uri) {
        String rawName = getDisplayName(uri);
        final String name = (rawName == null || rawName.isEmpty()) ? "imported_mod" : rawName;
        final String lower = name.toLowerCase();
        final String baseName = name.replaceFirst("(?i)\\.(zip|big)$", "");
        final File targetDir = new File(LauncherConfig.modsDir(), baseName);
        if (!targetDir.exists()) targetDir.mkdirs();

        toast("Import boshlandi: " + name);
        new Thread(() -> {
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) throw new Exception("Faylni ochib bo'lmadi");
                if (lower.endsWith(".zip")) {
                    try (ZipInputStream zis = new ZipInputStream(is)) {
                        ZipEntry e;
                        byte[] buf = new byte[32 * 1024];
                        String canonicalTarget = targetDir.getCanonicalPath() + File.separator;
                        while ((e = zis.getNextEntry()) != null) {
                            File out = new File(targetDir, e.getName());
                            if (!out.getCanonicalPath().startsWith(canonicalTarget)) continue;
                            if (e.isDirectory()) { out.mkdirs(); continue; }
                            File p = out.getParentFile();
                            if (p != null && !p.exists()) p.mkdirs();
                            try (FileOutputStream os = new FileOutputStream(out)) {
                                int r;
                                while ((r = zis.read(buf)) > 0) os.write(buf, 0, r);
                            }
                        }
                    }
                } else if (lower.endsWith(".big")) {
                    File out = new File(targetDir, name);
                    try (FileOutputStream os = new FileOutputStream(out)) {
                        byte[] buf = new byte[32 * 1024];
                        int r;
                        while ((r = is.read(buf)) > 0) os.write(buf, 0, r);
                    }
                } else {
                    throw new Exception("Faqat .zip yoki .big fayllar qo'llab-quvvatlanadi");
                }
                ui.post(() -> {
                    toast("✓ Mod qo'shildi: " + baseName);
                    renderCurrent();
                });
            } catch (Exception e) {
                LogRotator.log("Archive import failed: " + e.getMessage());
                ui.post(() -> showInfo("Import xatosi", String.valueOf(e.getMessage())));
            }
        }).start();
    }

    private String getDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return c.getString(idx);
            }
        } catch (Exception ignored) {}
        return null;
    }

    private void moveFolderWithProgress(File src, File dst, String cfgKey, boolean standalone) {
        if (src.getAbsolutePath().equals(dst.getAbsolutePath())) {
            if (cfgKey != null) LauncherConfig.putString(this, cfgKey, dst.getAbsolutePath());
            renderCurrent();
            return;
        }
        if (isSameOrInside(dst, src) || isSameOrInside(src, dst)) {
            showInfo("Noto'g'ri papka", "Bu papkani ko'chirib bo'lmaydi: u manzil papkasining ichida yoki uni o'z ichiga oladi.");
            return;
        }
        if (moveBox != null) moveBox.setVisibility(View.VISIBLE);
        new Thread(() -> {
            List<File> files = new ArrayList<>();
            collectFiles(src, files);
            long total = 0;
            for (File f : files) total += f.length();
            final long fTotal = Math.max(1L, total);
            long done = 0;
            try {
                byte[] buf = new byte[64 * 1024];
                for (File f : files) {
                    String rel = f.getAbsolutePath().substring(src.getAbsolutePath().length());
                    File out = new File(dst, rel);
                    File p = out.getParentFile();
                    if (p != null && !p.exists()) p.mkdirs();
                    try (FileInputStream in = new FileInputStream(f); FileOutputStream os = new FileOutputStream(out)) {
                        int r;
                        while ((r = in.read(buf)) > 0) {
                            os.write(buf, 0, r);
                            done += r;
                            int pct = (int) Math.min(99, (done * 100L) / fTotal);
                            long dNow = done;
                            ui.post(() -> {
                                if (moveBar != null) moveBar.setProgress(pct);
                                if (movePct != null) movePct.setText(pct + "%");
                                if (moveMeta != null) moveMeta.setText(
                                    (dNow / (1024 * 1024)) + " / " + (fTotal / (1024 * 1024)) + " MB -> " + dst.getAbsolutePath());
                            });
                        }
                    }
                }
                deleteRecursive(src);
                ui.post(() -> {
                    if (cfgKey != null) LauncherConfig.putString(this, cfgKey, dst.getAbsolutePath());
                    if (moveBar != null) moveBar.setProgress(100);
                    if (movePct != null) movePct.setText("100%");
                    toast(standalone ? "Alohida mod qo'shildi!" : "O'yin papkasi asl joyga ko'chirildi!");
                    renderCurrent();
                });
            } catch (Exception e) {
                LogRotator.log("Move failed: " + e.getMessage());
                ui.post(() -> toast("Ko'chirishda xato: " + e.getMessage()));
            }
        }).start();
    }

    private static boolean isSameOrInside(File child, File parent) {
        try {
            // Lower case: shared storage ignores it.
            String c = child.getCanonicalPath().toLowerCase(java.util.Locale.ROOT) + File.separator;
            String p = parent.getCanonicalPath().toLowerCase(java.util.Locale.ROOT) + File.separator;
            return c.startsWith(p);
        } catch (java.io.IOException e) {
            return true;
        }
    }

    private void collectFiles(File dir, List<File> out) {
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isDirectory()) collectFiles(f, out);
            else out.add(f);
        }
    }

    private void deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] list = f.listFiles();
            if (list != null) for (File c : list) deleteRecursive(c);
        }
        f.delete();
    }

    private void autoInstallDataPackIfNeeded() {
        String inst = DataPackInstaller.installedVersion(this);
        if (inst != null && !inst.isEmpty()) {
            dataPackStatus = inst + " (o'rnatilgan)";
            return;
        }
        if (dataPackInstalling) return;
        dataPackInstalling = true;
        dataPackStatus = "Avto-o'rnatilmoqda...";
        new Thread(() -> {
            DataPackInstaller.Result r = DataPackInstaller.install(this, new DataPackInstaller.Progress() {
                @Override public void onChecking() { ui.post(() -> dataPackStatus = "Tekshirilmoqda..."); }
                @Override public void onDownloading(long bytes, long total) {
                    int pct = total > 0 ? (int) ((bytes * 100L) / total) : 0;
                    ui.post(() -> dataPackStatus = "Yuklanmoqda: " + pct + "%");
                }
                @Override public void onInstalling() { ui.post(() -> dataPackStatus = "O'rnatilmoqda..."); }
            });
            ui.post(() -> {
                dataPackInstalling = false;
                if (r.ok) {
                    dataPackStatus = r.version + " (" + r.filesWritten + " ta fayl o'rnatildi)";
                    LauncherConfig.putString(this, "data_pack", r.version);
                    toast(dataPackStatus);
                } else {
                    dataPackStatus = "Xato: " + r.error;
                }
                if (currentTab == TAB_SHTAB && !setupMode) renderCurrent();
            });
        }).start();
    }

    private void forceInstallDataPack() {
        if (dataPackInstalling) { toast("Jarayon ketmoqda..."); return; }
        dataPackInstalling = true;
        toast("100126_QFE6A tekshirilmoqda...");
        new Thread(() -> {
            DataPackInstaller.Result r = DataPackInstaller.install(this, new DataPackInstaller.Progress() {
                @Override public void onChecking() { ui.post(() -> dataPackStatus = "Tekshirilmoqda..."); }
                @Override public void onDownloading(long bytes, long total) {}
                @Override public void onInstalling() {}
            });
            ui.post(() -> {
                dataPackInstalling = false;
                dataPackStatus = r.ok ? (r.version + " (" + r.filesWritten + " ta fayl)") : ("Xato: " + r.error);
                toast(dataPackStatus);
                renderCurrent();
            });
        }).start();
    }

    private void checkUpdate() {
        JSONObject cfg = LauncherConfig.load(this);
        String primary = cfg.optString("update_url", LauncherConfig.DEFAULT_UPDATE_URL);
        toast("Yangilanish tekshirilmoqda...");
        new Thread(() -> {
            String msg;
            try {
                JSONObject o = new JSONObject(fetchUrl(primary));
                msg = "Server versiyasi: " + o.optString("version", "?") + "\n" + o.optString("notes", "");
            } catch (Exception e1) {
                try {
                    JSONObject o = new JSONObject(fetchUrl(UPDATE_FALLBACK_URL));
                    msg = "GitHub versiyasi: " + o.optString("tag_name", "?");
                } catch (Exception e2) {
                    msg = "Tekshirib bo'lmadi: internetni tekshiring.";
                }
            }
            final String out = msg;
            ui.post(() -> showInfo("Yangilanish", out));
        }).start();
    }

    private String fetchUrl(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setConnectTimeout(7000);
        conn.setReadTimeout(7000);
        conn.setRequestProperty("User-Agent", "GeneralsUZ");
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
            StringBuilder sb = new StringBuilder();
            String l;
            while ((l = br.readLine()) != null) sb.append(l);
            return sb.toString();
        }
    }

    private void launchSelectedGame() {
        JSONObject cfg = LauncherConfig.load(this);
        LauncherConfig.save(this, cfg);
        LauncherConfig.Launch launch = LauncherConfig.plan(cfg);
        if (launch.gameDir == null || !launch.gameDir.isDirectory()) {
            showInfo("Papka topilmadi", "Tanlangan o'yin yoki mod papkasi topilmadi. Sozlashni tekshiring.");
            return;
        }
        LauncherConfig.setLaunchedFromShtab(this, true);
        SetupActivity.applyGameLanguageOverride(this, launch.gameDir.getAbsolutePath());
        ReplayCheckActivity.clearCheckMarkers(this);
        if (getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE) {
            startActivity(new Intent(this, GeneralsZHActivity.class));
            return;
        }
        pendingLaunchAfterRotation = true;
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (pendingLaunchAfterRotation && newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            pendingLaunchAfterRotation = false;
            startActivity(new Intent(this, GeneralsZHActivity.class));
        }
    }

    private void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { toast("Havola ochilmadi"); }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
