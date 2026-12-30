package local.muse.bridge;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

public class KeepAliveService extends Service {
    static final String CHANNEL_ID = "muse_bridge_keepalive_v2";
    static final int NOTIF_ID = 2026;
    static final String ACTION_START = "local.muse.bridge.KEEPALIVE_START";
    static final String ACTION_UPDATE = "local.muse.bridge.KEEPALIVE_UPDATE";
    static final String ACTION_STOP = "local.muse.bridge.KEEPALIVE_STOP";

    private PowerManager.WakeLock wakeLock;
    private WifiManager.WifiLock wifiLock;
    private BroadcastReceiver screenReceiver;

    static void syncStart(Context ctx, String text) {
        try {
            Intent i = new Intent(ctx.getApplicationContext(), KeepAliveService.class);
            i.setAction(ACTION_START);
            i.putExtra("text", text);
            ctx.getApplicationContext().startForegroundService(i);
        } catch (Exception ignored) {}
    }

    static void syncUpdate(Context ctx, String text) {
        try {
            Intent i = new Intent(ctx.getApplicationContext(), KeepAliveService.class);
            i.setAction(ACTION_UPDATE);
            i.putExtra("text", text);
            ctx.getApplicationContext().startService(i);
        } catch (Exception ignored) {}
    }

    static void syncStop(Context ctx) {
        KeepAliveReceiver.cancel(ctx);
        try {
            ctx.getApplicationContext().stopService(new Intent(ctx.getApplicationContext(), KeepAliveService.class));
        } catch (Exception ignored) {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        ensureChannel();
        acquireLocks();
        registerScreenWatcher();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            KeepAliveReceiver.cancel(this);
            if (Pilot.live != null) {
                Pilot.live.userStop("已在通知栏断开");
            } else {
                Pilot.setWantConnected(this, false);
            }
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }
        String text = intent != null && intent.hasExtra("text")
                ? intent.getStringExtra("text")
                : (Pilot.live != null ? Pilot.live.status : "后台永驻运行中");
        Notification n = buildNotification(text);
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(NOTIF_ID, n);
        }
        // 仅在 ACTION_START（启动/拉活）时触发保活检查；ACTION_UPDATE 只刷新通知文案，绝不循环重连
        if (ACTION_START.equals(action) && Pilot.wantConnected(this)) {
            KeepAliveReceiver.scheduleNext(this);
            if (Pilot.live != null && !Pilot.live.isRunning()) {
                Pilot.live.connectPersistent();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // 最近任务被划掉时立刻通过 AlarmManager 拉活
        if (Pilot.wantConnected(this)) {
            KeepAliveReceiver.scheduleNext(this);
            syncStart(this, "后台自动恢复中…");
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        unregisterScreenWatcher();
        releaseLocks();
        if (Pilot.wantConnected(this)) {
            KeepAliveReceiver.scheduleNext(this);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void registerScreenWatcher() {
        try {
            screenReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent i) {
                    if (Pilot.wantConnected(c) && Pilot.live != null) {
                        Pilot.live.heartbeatCheck("亮屏秒连巡检");
                    }
                }
            };
            IntentFilter f = new IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } catch (Exception ignored) {}
    }

    private void unregisterScreenWatcher() {
        try {
            if (screenReceiver != null) unregisterReceiver(screenReceiver);
        } catch (Exception ignored) {}
        screenReceiver = null;
    }

    private void ensureChannel() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Muse 后台永驻连接", NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("保持 Muse 远程桥接长连接不断开");
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private Notification buildNotification(String statusText) {
        Intent openIntent = new Intent(this, Main.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openPi = PendingIntent.getActivity(this, 1, openIntent, piFlags);

        Intent stopIntent = new Intent(this, KeepAliveService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 2, stopIntent, piFlags);

        int appCount = Pilot.apps.size();
        String sub = (statusText == null ? "后台永驻运行中" : statusText)
                + " · 已授权 " + appCount + " 个应用";

        return new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Muse 单机助手 · 永驻在线")
                .setContentText(sub)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(new Notification.Action.Builder(
                        null, "断开连接", stopPi).build())
                .build();
    }

    private void acquireLocks() {
        try {
            PowerManager pm = getSystemService(PowerManager.class);
            if (pm != null && wakeLock == null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MuseBridge::KeepAlive");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire();
            }
        } catch (Exception ignored) {}
        try {
            WifiManager wm = getApplicationContext().getSystemService(WifiManager.class);
            if (wm != null && wifiLock == null) {
                int mode = Build.VERSION.SDK_INT >= 29
                        ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                        : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                wifiLock = wm.createWifiLock(mode, "MuseBridge::WifiKeepAlive");
                wifiLock.setReferenceCounted(false);
                wifiLock.acquire();
            }
        } catch (Exception ignored) {}
    }

    private void releaseLocks() {
        try { if (wakeLock != null && wakeLock.isHeld()) wakeLock.release(); } catch (Exception ignored) {}
        try { if (wifiLock != null && wifiLock.isHeld()) wifiLock.release(); } catch (Exception ignored) {}
        wakeLock = null;
        wifiLock = null;
    }
}
