package com.generalsx.zerohour;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Single JSON config inside /storage/emulated/0/Generals/launcher_config.json
 * and unified directory layout for Generalsᵘᶻ.
 */
final class LauncherConfig {
    static final String ROOT_DIR_NAME = "Generals";
    static final String CONFIG_NAME = "launcher_config.json";
    static final String BASE_GENERALS_DIR = "Base_Generals";
    static final String GAME_ZH_DIR = "Game_ZeroHour";
    static final String GAME_STANDALONE_DIR = "Game_Standalone";
    static final String MODS_DIR = "zh-mods";
    static final String DATA_DIR = "Data";
    static final String DATA_GENERALS_DIR = "Generals_Data";
    static final String DATA_ZH_DIR = "ZeroHour_Data";
    static final String LOGS_DIR = "Logs";
    static final String VPN_PEERS_FILE = "vpn_peers.txt";
    static final String DEFAULT_UPDATE_URL = "https://otaxonov.uz/apies/generals/update.json";

    private LauncherConfig() {}

    static File rootDir() {
        File ext = Environment.getExternalStorageDirectory();
        if (ext == null) return null;
        File dir = new File(ext, ROOT_DIR_NAME);
        if (!dir.exists()) dir.mkdirs();
        return dir;
    }

    static File configFile() {
        File root = rootDir();
        return root != null ? new File(root, CONFIG_NAME) : null;
    }

    static File modsDir() {
        File root = rootDir();
        if (root == null) return null;
        File d = new File(root, MODS_DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File standaloneDir() {
        File root = rootDir();
        if (root == null) return null;
        File d = new File(root, GAME_STANDALONE_DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File logsDir() {
        File root = rootDir();
        if (root == null) return null;
        File d = new File(root, LOGS_DIR);
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File vpnPeersFile() {
        File root = rootDir();
        return root != null ? new File(root, VPN_PEERS_FILE) : null;
    }

    static void ensureLayout() {
        File root = rootDir();
        if (root == null) return;
        File nomedia = new File(root, ".nomedia");
        if (!nomedia.exists()) {
            try { nomedia.createNewFile(); } catch (IOException ignored) {}
        }
        String[] subdirs = {
            BASE_GENERALS_DIR, GAME_ZH_DIR, GAME_STANDALONE_DIR, MODS_DIR, LOGS_DIR,
            DATA_DIR + "/" + DATA_GENERALS_DIR,
            DATA_DIR + "/" + DATA_ZH_DIR
        };
        for (String sub : subdirs) {
            File d = new File(root, sub);
            if (!d.exists()) d.mkdirs();
        }
    }

    static JSONObject load(Context ctx) {
        ensureLayout();
        JSONObject obj = new JSONObject();
        File f = configFile();
        if (f != null && f.isFile()) {
            try (BufferedReader br = new BufferedReader(new FileReader(f))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                obj = new JSONObject(sb.toString());
            } catch (Exception ignored) {}
        }
        SharedPreferences prefs = ctx.getSharedPreferences(LocaleHelper.PREFS_NAME, Context.MODE_PRIVATE);
        try {
            if (!obj.has("generals_path")) {
                String p = prefs.getString(SetupActivity.PREF_GENERALS_GAME_PATH, "");
                if (p.isEmpty()) p = prefs.getString(SetupActivity.PREF_BASE_GENERALS_PATH, "");
                obj.put("generals_path", p);
            }
            if (!obj.has("zh_path")) {
                obj.put("zh_path", prefs.getString(SetupActivity.PREF_GAME_PATH, ""));
            }
            if (!obj.has("active_game")) {
                obj.put("active_game", prefs.getString(SetupActivity.PREF_GAME, SetupActivity.GAME_ZERO_HOUR));
            }
            if (!obj.has("app_lang")) {
                String l = LocaleHelper.getSavedLanguageTag(ctx);
                obj.put("app_lang", (l == null || l.isEmpty()) ? "uz" : l);
            }
            if (!obj.has("game_lang")) {
                String gt = LocaleHelper.getGameTextToken(ctx);
                obj.put("game_lang", (gt == null || gt.isEmpty()) ? "uzbek" : gt);
            }
            if (!obj.has("theme")) {
                obj.put("theme", ThemeHelper.getMode(ctx));
            }
            if (!obj.has("skip_intro")) {
                obj.put("skip_intro", true);
            }
            if (!obj.has("logs_enabled")) {
                obj.put("logs_enabled", true);
            }
            if (!obj.has("update_url")) {
                obj.put("update_url", DEFAULT_UPDATE_URL);
            }
            if (!obj.has("active_mods")) {
                obj.put("active_mods", new JSONArray());
            }
            if (!obj.has("vpn_ip")) obj.put("vpn_ip", "");
        } catch (Exception ignored) {}
        return obj;
    }

    static void save(Context ctx, JSONObject obj) {
        ensureLayout();
        File f = configFile();
        if (f != null) {
            try (FileWriter fw = new FileWriter(f, false)) {
                fw.write(obj.toString(2));
            } catch (Exception ignored) {}
        }
        SharedPreferences.Editor ed = ctx.getSharedPreferences(LocaleHelper.PREFS_NAME, Context.MODE_PRIVATE).edit();
        String gen = obj.optString("generals_path", "");
        String zh = obj.optString("zh_path", "");
        String game = obj.optString("active_game", SetupActivity.GAME_ZERO_HOUR);
        if (!gen.isEmpty()) {
            ed.putString(SetupActivity.PREF_GENERALS_GAME_PATH, gen);
            ed.putString(SetupActivity.PREF_BASE_GENERALS_PATH, gen);
        }
        // CRITICAL: SDL3Main.cpp reads plain-text markers in filesDir (cannot read SharedPreferences!).
        // Without generals_base_path.txt, Textures.big is missing and Zero Hour renders neon magenta!
        if (!gen.isEmpty()) {
            try (FileWriter fw = new FileWriter(new File(ctx.getFilesDir(), "generals_base_path.txt"), false)) {
                fw.write(gen + "\n");
            } catch (Exception ignored) {}
        }
        String activePath = SetupActivity.GAME_GENERALS.equals(game) ? gen : zh;
        if (!activePath.isEmpty()) {
            try (FileWriter fw = new FileWriter(new File(ctx.getFilesDir(), "gamedata_path.txt"), false)) {
                fw.write(activePath + "\n");
            } catch (Exception ignored) {}
        }
        if (!zh.isEmpty()) {
            ed.putString(SetupActivity.PREF_GAME_PATH, zh);
        }
        ed.putString(SetupActivity.PREF_GAME, game);
        ed.putBoolean(SetupActivity.PREF_SKIP_INTRO, obj.optBoolean("skip_intro", true));
        ed.apply();

        String appLang = obj.optString("app_lang", "uz");
        if (!appLang.isEmpty()) LocaleHelper.setSavedLanguageTag(ctx, appLang);
        String gameLang = obj.optString("game_lang", "uzbek");
        if (!gameLang.isEmpty()) LocaleHelper.setGameTextToken(ctx, gameLang);
        int theme = obj.optInt("theme", ThemeHelper.STANDARD);
        if (theme >= ThemeHelper.STANDARD && theme <= ThemeHelper.SYSTEM) {
            ThemeHelper.setMode(ctx, theme);
        }
    }

    static void putString(Context ctx, String key, String value) {
        JSONObject obj = load(ctx);
        try { obj.put(key, value == null ? "" : value); } catch (Exception ignored) {}
        save(ctx, obj);
    }

    static void putInt(Context ctx, String key, int value) {
        JSONObject obj = load(ctx);
        try { obj.put(key, value); } catch (Exception ignored) {}
        save(ctx, obj);
    }

    static void putBoolean(Context ctx, String key, boolean value) {
        JSONObject obj = load(ctx);
        try { obj.put(key, value); } catch (Exception ignored) {}
        save(ctx, obj);
    }

    static List<String> getActiveMods(Context ctx) {
        List<String> out = new ArrayList<>();
        JSONObject obj = load(ctx);
        JSONArray arr = obj.optJSONArray("active_mods");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String s = arr.optString(i, "");
                if (!s.isEmpty() && !out.contains(s)) out.add(s);
            }
        }
        return out;
    }

    static void setActiveMods(Context ctx, List<String> mods) {
        JSONObject obj = load(ctx);
        JSONArray arr = new JSONArray();
        for (String m : mods) arr.put(m);
        try { obj.put("active_mods", arr); } catch (Exception ignored) {}
        save(ctx, obj);
    }

    static File findLegacyModsDir(String zhPath) {
        if (zhPath != null && !zhPath.isEmpty()) {
            File m = new File(zhPath, "mods");
            if (m.isDirectory()) return m;
        }
        return null;
    }

    static boolean isBaseGeneralsDir(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        return new File(dir, "Terrain.big").isFile() || new File(dir, "Textures.big").isFile();
    }

    static boolean isZeroHourDir(File dir) {
        if (dir == null || !dir.isDirectory()) return false;
        return new File(dir, "INIZH.big").isFile();
    }
}
