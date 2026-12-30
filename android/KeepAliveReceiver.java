package local.muse.bridge;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;

public class KeepAliveReceiver extends BroadcastReceiver {
    static final String ACTION_HEARTBEAT = "local.muse.bridge.HEARTBEAT";
    static final long HEARTBEAT_MS = 25_000L;

    static void scheduleNext(Context ctx) {
        try {
            AlarmManager am = ctx.getSystemService(AlarmManager.class);
            if (am == null) return;
            PendingIntent pi = pending(ctx);
            long at = SystemClock.elapsedRealtime() + HEARTBEAT_MS;
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, pi);
        } catch (Exception ignored) {}
    }

    static void cancel(Context ctx) {
        try {
            AlarmManager am = ctx.getSystemService(AlarmManager.class);
            if (am != null) am.cancel(pending(ctx));
        } catch (Exception ignored) {}
    }

    private static PendingIntent pending(Context ctx) {
        Intent i = new Intent(ctx.getApplicationContext(), KeepAliveReceiver.class);
        i.setAction(ACTION_HEARTBEAT);
        return PendingIntent.getBroadcast(
                ctx.getApplicationContext(), 2027, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Pilot.wantConnected(context)) {
            cancel(context);
            return;
        }
        KeepAliveService.syncStart(context, Pilot.live != null ? Pilot.live.status : "自动保活唤醒中…");
        if (Pilot.live != null) {
            Pilot.live.heartbeatCheck("定时保活");
        }
        scheduleNext(context);
    }
}
