package com.example.coloros17ime.core.update;

import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Tự cập nhật trong nền từ GitHub Releases.
 *
 * Mỗi bản phát hành kèm tệp update.json (mã phiên bản, tên APK, mã băm SHA-256). Ứng dụng tự kiểm tra,
 * tự tải, rồi tự cài đè lúc người dùng không dùng tới. Từ Android 12, hệ thống cho một ứng dụng tự cài
 * bản mới của chính nó mà không hỏi, miễn là người dùng đã bật "Cho phép cài ứng dụng từ nguồn này" một lần.
 * Android luôn so chữ ký, nên bản không cùng khoá ký sẽ bị từ chối.
 *
 * Cấu hình đọc từ meta-data trong manifest: autoupdate.repo, autoupdate.wifi, autoupdate.screenoff.
 */
public final class AutoUpdate {
    public static final int CHECKING = 1, LATEST = 2, DOWNLOADING = 3, READY = 4, INSTALLING = 5, NEED_PERMISSION = 6, FAILED = 7;

    /** Báo ứng dụng đang bận (đang gọi, đang gõ) để hoãn việc cài. */
    public interface Gate { boolean busy(); }
    public interface Listener { void onState(int state, int percent, String text); }

    private static final int JOB_CHECK = 7301, JOB_INSTALL = 7302, NOTE = 7303;
    private static final long HOUR = 3600_000L;
    private static final String ACT_RESULT = ".autoupdate.RESULT", ACT_GO = ".autoupdate.GO", CHANNEL = "autoupdate";
    private static final ExecutorService POOL = Executors.newSingleThreadExecutor();
    private static volatile Gate gate;
    private static volatile int visible;
    private static boolean hooked;

    private AutoUpdate() { }

    /** Gọi ở Application.onCreate, hoặc ở onCreate của từng thành phần nếu ứng dụng không có lớp Application. */
    public static synchronized void start(Context c) {
        final Context app = c.getApplicationContext();
        if (!hooked && app instanceof Application) {
            hooked = true;
            ((Application) app).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityStarted(Activity a) {
                    visible++;
                    if (System.currentTimeMillis() - prefs(app).getLong("checked", 0) > HOUR / 2) run(app, false, null);
                }
                @Override public void onActivityStopped(Activity a) {
                    visible = Math.max(0, visible - 1);
                    if (visible == 0) ui().postDelayed(new Runnable() { @Override public void run() { installIfQuiet(app); } }, 20_000);
                }
                @Override public void onActivityCreated(Activity a, Bundle b) { }
                @Override public void onActivityResumed(Activity a) { }
                @Override public void onActivityPaused(Activity a) { }
                @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
                @Override public void onActivityDestroyed(Activity a) { }
            });
        }
        schedule(app);
    }

    public static void setGate(Gate g) { gate = g; }

    // ---------------------------------------------------------------- Trạng thái cho màn hình Cài đặt

    public static boolean enabled(Context c) { return prefs(c).getBoolean("on", true); }

    public static void setEnabled(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).apply();
        schedule(c.getApplicationContext());
        if (on) run(c.getApplicationContext(), false, null);
    }

    /** Hệ thống có cho ứng dụng này cài bản mới không (người dùng bật một lần trong Cài đặt của máy). */
    public static boolean canInstall(Context c) {
        if (Build.VERSION.SDK_INT < 26) return true;
        try { return (Boolean) PackageManager.class.getMethod("canRequestPackageInstalls").invoke(c.getPackageManager()); }
        catch (Exception e) { return false; }
    }

    public static void openPermission(Context c) {
        Intent i = new Intent("android.settings.MANAGE_UNKNOWN_APP_SOURCES", Uri.parse("package:" + c.getPackageName()));
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { c.startActivity(i); } catch (Exception e) {
            try { c.startActivity(new Intent("android.settings.SECURITY_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        }
    }

    /** Chỉ nhắc cấp quyền một lần, lúc mở ứng dụng. */
    public static boolean shouldAsk(Context c) { return enabled(c) && !canInstall(c) && !prefs(c).getBoolean("asked", false); }
    public static void markAsked(Context c) { prefs(c).edit().putBoolean("asked", true).apply(); }

    public static String version(Context c) { PackageInfo p = self(c); return p == null || p.versionName == null ? "?" : p.versionName; }
    public static String notes(Context c) { return prefs(c).getString("notes", ""); }

    /** Một câu ngắn nói đúng tình trạng hiện tại. */
    public static String status(Context c) {
        SharedPreferences s = prefs(c);
        if (!canInstall(c)) return "Cần bạn cho phép cài đặt một lần";
        if (!enabled(c)) return "Đang tắt";
        if (staged(c) != null && s.getBoolean("confirm", false)) return "Bản " + s.getString("readyName", "mới") + " đã tải xong, máy cần bạn xác nhận";
        if (staged(c) != null) return "Bản " + s.getString("readyName", "mới") + " đã tải xong, sẽ tự cài khi bạn không dùng";
        String err = s.getString("error", "");
        if (err.length() > 0) return err;
        long up = s.getLong("updated", 0), at = s.getLong("checked", 0);
        if (up > 0 && System.currentTimeMillis() - up < 72 * HOUR) return "Đã tự lên bản " + version(c) + " lúc " + time(up);
        return at == 0 ? "Sẽ tự kiểm tra khi có mạng" : "Đang là bản mới nhất, kiểm tra lúc " + time(at);
    }

    // ---------------------------------------------------------------- Kiểm tra và tải

    /** Người dùng bấm "Cập nhật ngay": kiểm tra, tải và cài luôn. */
    public static void checkNow(Context c, Listener l) { run(c.getApplicationContext(), true, l); }

    private static void run(final Context c, final boolean manual, final Listener l) {
        POOL.execute(new Runnable() { @Override public void run() { work(c, manual, l); } });
    }

    private static void work(Context c, boolean manual, Listener l) {
        SharedPreferences s = prefs(c);
        if (!manual && !enabled(c)) return;
        try {
            tell(l, CHECKING, 0, "Đang kiểm tra…");
            String base = base(c);
            byte[] raw = get(base + "/latest/download/update.json", 64 * 1024);
            if (raw == null) {
                s.edit().putLong("checked", System.currentTimeMillis()).remove("error").apply();
                tell(l, LATEST, 100, "Chưa có bản phát hành nào"); return;
            }
            JSONObject j = new JSONObject(new String(raw, "UTF-8"));
            int code = j.getInt("code"), mine = self(c).versionCode;
            String name = j.optString("name", "" + code), tag = j.getString("tag"), apk = j.getString("apk"), sha = j.getString("sha256").toLowerCase(Locale.ROOT);
            s.edit().putLong("checked", System.currentTimeMillis()).remove("error").apply();
            if (code <= mine) { clear(c); tell(l, LATEST, 100, "Bạn đang dùng bản mới nhất (" + version(c) + ")"); return; }
            if (!manual && s.getInt("failCode", 0) == code && s.getInt("failCount", 0) >= 3) return;

            File f = file(c, code);
            if (!(f.exists() && sha.equals(hash(f)))) {
                if (!manual && flag(c, "autoupdate.wifi") && metered(c)) { s.edit().putString("error", "Bản " + name + " đang chờ Wi-Fi để tải").apply(); return; }
                clear(c);
                f.getParentFile().mkdirs();
                File part = new File(f.getPath() + ".part");
                download(base + "/download/" + Uri.encode(tag) + "/" + Uri.encode(apk), part, j.optLong("size", 0), name, l);
                if (!sha.equals(hash(part))) { part.delete(); throw new Exception("Tệp tải về bị lỗi, sẽ thử lại sau"); }
                if (!part.renameTo(f)) throw new Exception("Máy không đủ chỗ trống để cập nhật");
            }
            PackageInfo p = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
            if (p == null || !c.getPackageName().equals(p.packageName) || p.versionCode <= mine) { clear(c); throw new Exception("Bản phát hành không đúng ứng dụng này"); }
            s.edit().putInt("ready", code).putString("readyName", name).putString("notes", j.optString("notes", ""))
                    .putLong("readyAt", s.getInt("ready", 0) == code ? s.getLong("readyAt", System.currentTimeMillis()) : System.currentTimeMillis()).apply();
            tell(l, READY, 100, "Đã tải xong bản " + name);
            if (manual) {
                if (!canInstall(c)) { tell(l, NEED_PERMISSION, 100, "Cần cho phép cài đặt một lần"); return; }
                tell(l, INSTALLING, 100, "Đang cài bản " + name + ", ứng dụng sẽ đóng vài giây");
                Thread.sleep(900);
                commit(c, f, true);
            } else tryInstall(c);
        } catch (Exception e) {
            String m = e instanceof java.io.IOException || e.getMessage() == null ? "Không có mạng hoặc GitHub chưa phản hồi" : e.getMessage();
            if (manual) tell(l, FAILED, 0, m);
            else if (!(e instanceof java.io.IOException)) s.edit().putString("error", m).apply();
        }
    }

    /** Cài bản đã tải nếu lúc này không làm phiền ai; chưa được thì hẹn lại. */
    private static void installIfQuiet(final Context c) {
        POOL.execute(new Runnable() { @Override public void run() { tryInstall(c); } });
    }

    private static void tryInstall(Context c) {
        File f = staged(c);
        SharedPreferences s = prefs(c);
        if (f == null || !enabled(c) || !canInstall(c) || s.getBoolean("confirm", false)) return;
        Gate g = gate;
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        boolean late = System.currentTimeMillis() - s.getLong("readyAt", 0) > 24 * HOUR;
        boolean quiet = visible == 0 && (g == null || !g.busy()) && (late || !flag(c, "autoupdate.screenoff") || !pm.isInteractive());
        if (!quiet) { retryLater(c); return; }
        if (Build.VERSION.SDK_INT < 31) { offer(c, s.getString("readyName", "mới")); return; }
        try { commit(c, f, false); } catch (Exception e) { retryLater(c); }
    }

    private static void commit(Context c, File f, boolean manual) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo o : pi.getMySessions()) try { pi.abandonSession(o.getSessionId()); } catch (Exception ignored) { }
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        sp.setSize(f.length());
        if (Build.VERSION.SDK_INT >= 31) PackageInstaller.SessionParams.class.getMethod("setRequireUserAction", int.class).invoke(sp, 2 /* USER_ACTION_NOT_REQUIRED */);
        int id = pi.createSession(sp);
        PackageInstaller.Session se = pi.openSession(id);
        try {
            InputStream in = new FileInputStream(f);
            OutputStream out = se.openWrite("base.apk", 0, f.length());
            try { copy(in, out); se.fsync(out); } finally { out.close(); in.close(); }
            prefs(c).edit().putBoolean("manual", manual).putInt("trying", prefs(c).getInt("ready", 0)).commit();
            Intent i = new Intent(c, Receiver.class).setAction(c.getPackageName() + ACT_RESULT);
            se.commit(PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | mutable()).getIntentSender());
        } finally { se.close(); }
    }

    // ---------------------------------------------------------------- Nhận kết quả từ hệ thống

    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent in) {
            String a = in.getAction() == null ? "" : in.getAction();
            SharedPreferences s = prefs(c);
            if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
                boolean manual = s.getBoolean("manual", false), ours = s.getInt("trying", 0) == self(c).versionCode;
                SharedPreferences.Editor e = s.edit().remove("trying").remove("manual").remove("error").remove("confirm").remove("failCode").remove("failCount");
                if (ours) e.putLong("updated", System.currentTimeMillis());
                e.apply();
                clear(c); schedule(c);
                if (ours && manual) note(c, "Đã lên bản " + version(c), "Chạm để mở lại ứng dụng", PendingIntent.getActivity(c, 1, c.getPackageManager().getLaunchIntentForPackage(c.getPackageName()), fixed()));
            } else if (a.endsWith(ACT_GO)) {
                final Context app = c.getApplicationContext();
                final PendingResult r = goAsync();
                POOL.execute(new Runnable() { @Override public void run() { try { File f = staged(app); if (f != null) commit(app, f, true); } catch (Exception ignored) { } finally { r.finish(); } } });
            } else if (a.endsWith(ACT_RESULT)) {
                int st = in.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
                if (st == PackageInstaller.STATUS_SUCCESS) return;
                if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                    Intent ask = in.getParcelableExtra(Intent.EXTRA_INTENT);
                    if (ask == null) return;
                    ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    if (visible > 0 || Build.VERSION.SDK_INT < 29) { try { c.startActivity(ask); return; } catch (Exception ignored) { } }
                    s.edit().putBoolean("confirm", true).apply();
                    note(c, "Bản " + s.getString("readyName", "mới") + " đã sẵn sàng", "Máy cần bạn xác nhận. Chạm để cài", PendingIntent.getActivity(c, 2, ask, PendingIntent.FLAG_UPDATE_CURRENT | mutable()));
                    return;
                }
                if (st == PackageInstaller.STATUS_FAILURE_ABORTED) { s.edit().putString("error", "Bạn đã huỷ lần cài vừa rồi").apply(); return; }
                int code = s.getInt("trying", 0), n = s.getInt("failCode", 0) == code ? s.getInt("failCount", 0) + 1 : 1;
                String why = st == PackageInstaller.STATUS_FAILURE_CONFLICT || st == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ? "Bản mới khác khoá ký với bản đang cài, cần cài tay một lần"
                        : st == PackageInstaller.STATUS_FAILURE_STORAGE ? "Máy không đủ chỗ trống để cập nhật" : "Máy từ chối cài bản mới, sẽ thử lại sau";
                s.edit().putInt("failCode", code).putInt("failCount", n).putString("error", why).apply();
                if (n >= 3) clear(c);
            }
        }
    }

    /** Việc nền định kỳ. */
    public static final class Job extends JobService {
        @Override public boolean onStartJob(final JobParameters p) {
            final Context c = getApplicationContext();
            POOL.execute(new Runnable() { @Override public void run() {
                if (p.getJobId() == JOB_CHECK) work(c, false, null); else tryInstall(c);
                jobFinished(p, false);
            } });
            return true;
        }
        @Override public boolean onStopJob(JobParameters p) { return true; }
    }

    private static void schedule(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        if (!enabled(c)) { js.cancel(JOB_CHECK); js.cancel(JOB_INSTALL); return; }
        for (JobInfo j : js.getAllPendingJobs()) if (j.getId() == JOB_CHECK) return;
        JobInfo.Builder b = new JobInfo.Builder(JOB_CHECK, new ComponentName(c, Job.class)).setPeriodic(6 * HOUR)
                .setRequiredNetworkType(flag(c, "autoupdate.wifi") ? JobInfo.NETWORK_TYPE_UNMETERED : JobInfo.NETWORK_TYPE_ANY);
        persist(c, js, b);
    }

    private static void retryLater(Context c) {
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) persist(c, js, new JobInfo.Builder(JOB_INSTALL, new ComponentName(c, Job.class)).setMinimumLatency(HOUR / 4).setOverrideDeadline(HOUR / 2));
    }

    private static void persist(Context c, JobScheduler js, JobInfo.Builder b) {
        boolean boot = c.getPackageManager().checkPermission("android.permission.RECEIVE_BOOT_COMPLETED", c.getPackageName()) == PackageManager.PERMISSION_GRANTED;
        try { js.schedule(b.setPersisted(boot).build()); } catch (Exception ignored) { }
    }

    // ---------------------------------------------------------------- Phần phụ

    private static void offer(Context c, String name) {
        note(c, "Bản " + name + " đã sẵn sàng", "Chạm để cài", PendingIntent.getBroadcast(c, 3, new Intent(c, Receiver.class).setAction(c.getPackageName() + ACT_GO), fixed()));
    }

    private static void note(Context c, String title, String text, PendingIntent go) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        try {
            Notification.Builder b = new Notification.Builder(c);
            if (Build.VERSION.SDK_INT >= 26) {
                Class<?> ch = Class.forName("android.app.NotificationChannel");
                Object o = ch.getConstructor(String.class, CharSequence.class, int.class).newInstance(CHANNEL, "Cập nhật ứng dụng", 2 /* IMPORTANCE_LOW */);
                NotificationManager.class.getMethod("createNotificationChannel", ch).invoke(nm, o);
                Notification.Builder.class.getMethod("setChannelId", String.class).invoke(b, CHANNEL);
            }
            nm.notify(NOTE, b.setSmallIcon(android.R.drawable.stat_sys_download_done).setContentTitle(title).setContentText(text).setContentIntent(go).setAutoCancel(true).build());
        } catch (Exception ignored) { }
    }

    private static String base(Context c) {
        Object v = meta(c).get("autoupdate.repo");
        String r = v == null ? "" : v.toString();
        return r.startsWith("http") ? r : "https://github.com/" + r + "/releases";
    }

    private static byte[] get(String url, int max) throws Exception {
        HttpURLConnection h = open(url);
        try {
            int st = h.getResponseCode();
            if (st == 404) return null;
            if (st != 200) throw new java.io.IOException("HTTP " + st);
            InputStream in = h.getInputStream(); ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) { o.write(b, 0, n); if (o.size() > max) throw new java.io.IOException("quá lớn"); }
            return o.toByteArray();
        } finally { h.disconnect(); }
    }

    private static void download(String url, File to, long size, String name, Listener l) throws Exception {
        HttpURLConnection h = open(url);
        try {
            if (h.getResponseCode() != 200) throw new java.io.IOException("HTTP " + h.getResponseCode());
            InputStream in = h.getInputStream(); FileOutputStream o = new FileOutputStream(to);
            try {
                byte[] b = new byte[32768]; int n, last = -1; long done = 0;
                while ((n = in.read(b)) > 0) {
                    o.write(b, 0, n); done += n;
                    int p = size > 0 ? (int) Math.min(99, done * 100 / size) : 0;
                    if (p != last) { last = p; tell(l, DOWNLOADING, p, "Đang tải bản " + name + " · " + p + "%"); }
                }
                o.getFD().sync();
            } finally { o.close(); }
        } finally { h.disconnect(); }
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(12_000); h.setReadTimeout(25_000); h.setInstanceFollowRedirects(true); h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "AutoUpdate"); h.setRequestProperty("Cache-Control", "no-cache");
        return h;
    }

    private static String hash(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256"); InputStream in = new FileInputStream(f); byte[] b = new byte[65536]; int n;
        try { while ((n = in.read(b)) > 0) d.update(b, 0, n); } finally { in.close(); }
        StringBuilder s = new StringBuilder(); for (byte x : d.digest()) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }

    private static void copy(InputStream in, OutputStream out) throws Exception { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }

    private static File dir(Context c) { return new File(c.getNoBackupFilesDir(), "capnhat"); }
    private static File file(Context c, int code) { return new File(dir(c), code + ".apk"); }
    private static File staged(Context c) {
        int code = prefs(c).getInt("ready", 0);
        if (code == 0) return null;
        PackageInfo p = self(c); File f = file(c, code);
        return p != null && code > p.versionCode && f.exists() ? f : null;
    }
    private static void clear(Context c) {
        File[] l = dir(c).listFiles(); if (l != null) for (File f : l) f.delete();
        prefs(c).edit().remove("ready").remove("confirm").remove("readyName").remove("readyAt").apply();
    }

    private static PackageInfo self(Context c) { try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0); } catch (Exception e) { return null; } }
    private static Bundle meta(Context c) {
        try { Bundle b = c.getPackageManager().getApplicationInfo(c.getPackageName(), PackageManager.GET_META_DATA).metaData; return b == null ? new Bundle() : b; } catch (Exception e) { return new Bundle(); }
    }
    private static boolean flag(Context c, String k) { return meta(c).getBoolean(k, false); }
    private static boolean metered(Context c) { try { return ((ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE)).isActiveNetworkMetered(); } catch (Exception e) { return false; } }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("auto_update", Context.MODE_PRIVATE); }
    private static String time(long t) { return new SimpleDateFormat("HH:mm d/M", Locale.ROOT).format(new Date(t)); }
    private static int mutable() { return Build.VERSION.SDK_INT >= 31 ? 0x02000000 /* FLAG_MUTABLE */ : 0; }
    private static int fixed() { return PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0); }
    private static Handler ui() { return new Handler(Looper.getMainLooper()); }
    private static void tell(final Listener l, final int st, final int p, final String t) { if (l != null) ui().post(new Runnable() { @Override public void run() { l.onState(st, p, t); } }); }
}
