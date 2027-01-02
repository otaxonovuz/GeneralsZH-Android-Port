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
            if (!obj.has("standalone_path")) obj.put("standalone_path", "");
            // Up to 1.7.1 choosing a standalone mod overwrote zh_path with it: put both back.
            String zhNow = obj.optString("zh_path", "");
            if (isInStandaloneDir(zhNow)) {
                File zhDir = new File(rootDir(), GAME_ZH_DIR);
                obj.put("standalone_path", zhNow);
                obj.put("zh_path", isZeroHourDir(zhDir) ? zhDir.getAbsolutePath() : "");
                prefs.edit().remove(SetupActivity.PREF_GAME_PATH).apply();
            }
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
        Launch launch = plan(obj);
        game = launch.game;
        String activePath = launch.gameDir == null ? "" : launch.gameDir.getAbsolutePath();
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

    // ---------------------------------------------------------------- what to start

    static final String STANDALONE_MARKER = "standalone_active.txt";
    private static final String PREF_FROM_SHTAB = "launched_from_shtab";

    /** What the launcher's current choice starts. */
    static final class Launch {
        String game;          // SetupActivity.GAME_*: which engine
        File gameDir;         // the folder the engine runs in; null when it cannot be resolved
        File standalone;      // the chosen Game_Standalone folder, or null
        File overlayMod;      // set when that folder is not a full game: mounted over Zero Hour
    }

    static Launch plan(JSONObject cfg) {
        Launch l = new Launch();
        String path = cfg.optString("standalone_path", "");
        if (!path.isEmpty()) {
            l.standalone = new File(path);
            File full = findWithFile(l.standalone, "INIZH.big", 2);
            if (full != null) {
                l.game = SetupActivity.GAME_ZERO_HOUR;
                l.gameDir = full;
                return l;
            }
            full = findWithFile(l.standalone, "INI.big", 2);
            if (full != null) {
                l.game = SetupActivity.GAME_GENERALS;
                l.gameDir = full;
                return l;
            }
            l.game = SetupActivity.GAME_ZERO_HOUR;
            String zh = cfg.optString("zh_path", "");
            if (l.standalone.isDirectory() && !zh.isEmpty()) {
                l.overlayMod = l.standalone;
                l.gameDir = new File(zh);
            }
            return l;
        }
        l.game = SetupActivity.GAME_GENERALS.equals(cfg.optString("active_game", SetupActivity.GAME_ZERO_HOUR))
            ? SetupActivity.GAME_GENERALS : SetupActivity.GAME_ZERO_HOUR;
        String dir = cfg.optString(SetupActivity.GAME_GENERALS.equals(l.game) ? "generals_path" : "zh_path", "");
        if (!dir.isEmpty()) l.gameDir = new File(dir);
        return l;
    }

    /** dir itself or a folder at most {@code depth} levels below it that holds the file. */
    private static File findWithFile(File dir, String name, int depth) {
        File[] children = dir.listFiles();
        if (children == null) return null;
        for (File f : children) {
            if (f.isFile() && f.getName().equalsIgnoreCase(name)) return dir;
        }
        if (depth <= 0) return null;
        for (File f : children) {
            if (f.isDirectory() && !f.getName().startsWith(".")) {
                File found = findWithFile(f, name, depth - 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static boolean isInStandaloneDir(String path) {
        File root = rootDir();
        return root != null && path != null
            && path.startsWith(new File(root, GAME_STANDALONE_DIR).getAbsolutePath() + File.separator);
    }

    /** True when the game was last started from the Shtab launcher, not from SetupActivity. */
    static boolean launchedFromShtab(Context ctx) {
        return ctx.getSharedPreferences(LocaleHelper.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(PREF_FROM_SHTAB, false);
    }

    static void setLaunchedFromShtab(Context ctx, boolean value) {
        ctx.getSharedPreferences(LocaleHelper.PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(PREF_FROM_SHTAB, value).apply();
    }

    /** Tells the engine a full standalone mod is running (SDL3Main.cpp reads it). */
    static void writeStandaloneMarker(Context ctx, boolean standalone) {
        File marker = new File(ctx.getFilesDir(), STANDALONE_MARKER);
        if (!standalone) {
            marker.delete();
            return;
        }
        try (FileWriter fw = new FileWriter(marker, false)) {
            fw.write("1\n");
        } catch (IOException e) {
            LogRotator.log("standalone marker write failed: " + e.getMessage());
        }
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
