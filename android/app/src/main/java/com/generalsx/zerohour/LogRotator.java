package com.generalsx.zerohour;

import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Splits launcher/game logs inside /storage/emulated/0/Generals/Logs/
 * into up to 3 chunks (max 1.5 MB each) with ON/OFF toggle and one-tap clear.
 */
final class LogRotator {
    private static final long MAX_CHUNK_BYTES = 1536L * 1024L;
    private static final String F1 = "log_1.txt";
    private static final String F2 = "log_2.txt";
    private static final String F3 = "log_3.txt";
    private static volatile boolean sEnabled = true;

    private LogRotator() {}

    static void setEnabled(boolean enabled) {
        sEnabled = enabled;
    }

    static boolean isEnabled() {
        return sEnabled;
    }

    static synchronized void log(String line) {
        if (!sEnabled) return;
        File dir = LauncherConfig.logsDir();
        if (dir == null) return;
        File f1 = new File(dir, F1);
        if (f1.isFile() && f1.length() >= MAX_CHUNK_BYTES) {
            File f2 = new File(dir, F2);
            File f3 = new File(dir, F3);
            if (f3.exists()) f3.delete();
            if (f2.exists()) f2.renameTo(f3);
            f1.renameTo(f2);
            f1 = new File(dir, F1);
        }
        String ts = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        try (FileWriter fw = new FileWriter(f1, true)) {
            fw.write("[" + ts + "] " + line + "\n");
        } catch (Exception ignored) {}
    }

    static synchronized int clearAll() {
        File dir = LauncherConfig.logsDir();
        if (dir == null || !dir.isDirectory()) return 0;
        File[] files = dir.listFiles();
        if (files == null) return 0;
        int removed = 0;
        for (File f : files) {
            if (f.isFile() && f.delete()) removed++;
        }
        return removed;
    }

    static String summary() {
        File dir = LauncherConfig.logsDir();
        if (dir == null || !dir.isDirectory()) return "0 KB";
        File[] files = dir.listFiles();
        if (files == null) return "0 KB";
        long bytes = 0;
        int count = 0;
        for (File f : files) {
            if (f.isFile()) { bytes += f.length(); count++; }
        }
        return count + " fayl · " + (bytes / 1024L) + " KB";
    }
}
