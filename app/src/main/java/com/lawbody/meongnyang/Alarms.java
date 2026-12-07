package com.lawbody.meongnyang;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.app.Notification;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

/** 재는 시간 알림: 웹에서 [{feat,h,m,title,body}] 목록을 받아 매일 그 시각에 알림 */
public class Alarms extends BroadcastReceiver {
    static final String CH = "remind";

    static SharedPreferences sp(Context c) { return c.getSharedPreferences("alarms", Context.MODE_PRIVATE); }

    static void save(Context c, String json) { sp(c).edit().putString("list", json).apply(); scheduleAll(c); }

    static PendingIntent pi(Context c, int i, JSONObject a) {
        Intent it = new Intent(c, Alarms.class).setAction("mnc.alarm." + i);
        if (a != null) it.putExtra("a", a.toString());
        return PendingIntent.getBroadcast(c, 1000 + i, it, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void scheduleAll(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        int old = sp(c).getInt("n", 0);
        for (int i = 0; i < old; i++) am.cancel(pi(c, i, null));
        int n = 0;
        try {
            JSONArray l = new JSONArray(sp(c).getString("list", "[]"));
            for (int i = 0; i < l.length(); i++) {
                JSONObject a = l.getJSONObject(i);
                Calendar t = Calendar.getInstance();
                t.set(Calendar.HOUR_OF_DAY, a.getInt("h")); t.set(Calendar.MINUTE, a.getInt("m"));
                t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0);
                if (t.getTimeInMillis() <= System.currentTimeMillis() + 5000) t.add(Calendar.DAY_OF_MONTH, 1);
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.getTimeInMillis(), pi(c, i, a));
                n = i + 1;
            }
        } catch (Exception ignored) {}
        sp(c).edit().putInt("n", n).apply();
    }

    @Override
    public void onReceive(Context c, Intent it) {
        String act = it.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(act) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(act)) { scheduleAll(c); return; }
        try {
            JSONObject a = new JSONObject(it.getStringExtra("a"));
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CH, "재는 시간 알림", NotificationManager.IMPORTANCE_HIGH));
            Intent open = new Intent(c, MainActivity.class).putExtra("feat", a.optString("feat"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent tap = PendingIntent.getActivity(c, 2000 + a.optString("feat").hashCode() % 100, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(c, CH).setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(a.optString("title")).setContentText(a.optString("body"))
                .setContentIntent(tap).setAutoCancel(true).build();
            nm.notify(3000 + (a.optInt("h") * 60 + a.optInt("m")), n);
        } catch (Exception ignored) {}
        scheduleAll(c);   // 다음 날 것 다시 걸기
    }
}
