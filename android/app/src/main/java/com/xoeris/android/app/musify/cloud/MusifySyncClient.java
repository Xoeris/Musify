package com.xoeris.android.app.musify.cloud;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import xime.media.Metadata;
import xime.media.music.MusicEngine;

/**
 * Bidirectional real-time playback sync & Spotify-Connect-style Play On-Device between
 * Musify Android and Musify Desktop via api.xoeris.com.
 */
public class MusifySyncClient {
    private static final String TAG = "MusifySyncClient";
    private static final String SYNC_URL = "https://api.xoeris.com/api/sarah/musify-sync";
    private static final String PREFS = "musify_sync_prefs";
    private static final String KEY_USER_KEY = "musify_sync_user_key";
    private static final String KEY_DEVICE_ID = "musify_sync_device_id";
    private static final long LOCAL_ACTION_GRACE_MS = 3500L;

    public static final class DeviceInfo {
        public final String deviceId;
        public final String deviceName;
        public final String clientType;
        public final boolean isSelf;
        public final boolean isActive;

        public DeviceInfo(String deviceId, String deviceName, String clientType, boolean isSelf, boolean isActive) {
            this.deviceId = deviceId;
            this.deviceName = deviceName;
            this.clientType = clientType;
            this.isSelf = isSelf;
            this.isActive = isActive;
        }
    }

    public interface OnDevicesChangedListener {
        void onDevicesChanged(List<DeviceInfo> devices, String activeDeviceId, boolean playingOnOtherDevice);
    }

    private static volatile MusifySyncClient instance;
    private final Context ctx;
    private final String userKey;
    private final String deviceId;
    private final String deviceName;

    private MusicEngine engine;
    private ScheduledExecutorService scheduler;
    private ScheduledFuture<?> task;
    private boolean running = false;

    private volatile boolean pendingPush = false;
    private volatile String pendingActiveDeviceId = null;
    private volatile long lastLocalActionMs = 0;
    private volatile long lastPushMs = 0;
    private volatile long suppressPushUntilMs = 0;
    private String lastAppliedUpdatedAt = "";
    private String lastLocalTitle = "";
    private boolean lastLocalPlaying = false;
    private long lastLocalPosMs = 0;
    private long lastLocalCheckMs = 0;
    private String lastLocalQueueSig = "";

    private volatile String activeDeviceId = "";
    private volatile List<DeviceInfo> connectedDevices = Collections.emptyList();
    private final List<OnDevicesChangedListener> listeners = new ArrayList<>();

    public static MusifySyncClient getInstance(Context ctx) {
        if (instance == null) {
            synchronized (MusifySyncClient.class) {
                if (instance == null) {
                    instance = new MusifySyncClient(ctx.getApplicationContext());
                }
            }
        }
        return instance;
    }

    private MusifySyncClient(Context ctx) {
        this.ctx = ctx;
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String saved = prefs.getString(KEY_USER_KEY, null);
        if (saved == null) {
            saved = UUID.randomUUID().toString();
            prefs.edit().putString(KEY_USER_KEY, saved).apply();
        }
        this.userKey = saved;
        String devId = prefs.getString(KEY_DEVICE_ID, null);
        if (devId == null) {
            devId = "android-" + UUID.randomUUID().toString();
            prefs.edit().putString(KEY_DEVICE_ID, devId).apply();
        }
        this.deviceId = devId;
        String model = (Build.MODEL != null ? Build.MODEL.trim() : "Android");
        this.deviceName = model + " (Android)";
        this.connectedDevices = Collections.singletonList(new DeviceInfo(deviceId, deviceName, "android", true, true));
    }

    public String getDeviceId() {
        return deviceId;
    }

    public String getActiveDeviceId() {
        return activeDeviceId;
    }

    public boolean isPlayingOnOtherDevice() {
        return activeDeviceId != null && !activeDeviceId.isEmpty() && !deviceId.equals(activeDeviceId);
    }

    public List<DeviceInfo> getConnectedDevices() {
        return connectedDevices;
    }

    public void addDevicesListener(OnDevicesChangedListener listener) {
        synchronized (listeners) {
            if (!listeners.contains(listener)) listeners.add(listener);
        }
    }

    public void removeDevicesListener(OnDevicesChangedListener listener) {
        synchronized (listeners) {
            listeners.remove(listener);
        }
    }

    private void notifyDevicesChanged() {
        List<OnDevicesChangedListener> copy;
        synchronized (listeners) {
            copy = new ArrayList<>(listeners);
        }
        final List<DeviceInfo> devs = connectedDevices;
        final String active = activeDeviceId;
        final boolean other = isPlayingOnOtherDevice();
        new Handler(Looper.getMainLooper()).post(() -> {
            for (OnDevicesChangedListener l : copy) {
                try { l.onDevicesChanged(devs, active, other); } catch (Exception ignored) {}
            }
        });
    }

    public synchronized void start(MusicEngine engine) {
        this.engine = engine;
        if (running) return;
        running = true;
        lastLocalCheckMs = System.currentTimeMillis();
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "MusifySyncClient");
            t.setDaemon(true);
            return t;
        });
        task = scheduler.scheduleAtFixedRate(this::tick, 1, 1, TimeUnit.SECONDS);
    }

    public synchronized void stop() {
        running = false;
        if (task != null) task.cancel(false);
        if (scheduler != null) scheduler.shutdownNow();
        engine = null;
    }

    public void transferPlaybackTo(String targetDeviceId) {
        if (targetDeviceId == null || targetDeviceId.isEmpty()) return;
        activeDeviceId = targetDeviceId;
        boolean isSelf = deviceId.equals(targetDeviceId);
        MusicEngine eng = engine;
        if (eng != null && eng.getMusic() != null) {
            eng.getMusic().setRemoteMuted(!isSelf);
            if (isSelf && !eng.getMusic().isPlaying()) {
                try { eng.togglePlayback(); } catch (Exception ignored) {}
            }
        }
        pendingActiveDeviceId = targetDeviceId;
        lastLocalActionMs = System.currentTimeMillis();
        pendingPush = true;
        notifyDevicesChanged();
    }

    public void showDevicePickerDialog(Activity activity) {
        if (activity == null || activity.isFinishing()) return;
        List<DeviceInfo> devs = connectedDevices;
        if (devs == null || devs.isEmpty()) {
            devs = Collections.singletonList(new DeviceInfo(deviceId, deviceName, "android", true, true));
        }
        final List<DeviceInfo> snapshot = new ArrayList<>(devs);

        final android.app.Dialog dialog = new android.app.Dialog(activity);
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
        android.view.View root = android.view.LayoutInflater.from(activity)
                .inflate(com.xoeris.android.app.musify.R.layout.dialog_glass_card, null);
        dialog.setContentView(root);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().setLayout(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            );
            dialog.setOnShowListener(di -> {
                if (dialog.getWindow() != null && activity.getWindow() != null) {
                    xime.ui.utils.Window.applyGlassToPanel(
                            dialog.getWindow().getDecorView(),
                            activity.getWindow().getDecorView()
                    );
                }
            });
        }

        android.widget.LinearLayout box = root.findViewById(com.xoeris.android.app.musify.R.id.glassDialogContent);
        float density = activity.getResources().getDisplayMetrics().density;
        int dp8 = Math.round(8 * density);
        int dp12 = Math.round(12 * density);
        int dp14 = Math.round(14 * density);
        int dp16 = Math.round(16 * density);

        android.widget.TextView title = new android.widget.TextView(activity);
        title.setText("Connect to a device");
        title.setTextSize(19f);
        title.setTextColor(android.graphics.Color.WHITE);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, 0, 0, dp12);
        box.addView(title);

        for (int i = 0; i < snapshot.size(); i++) {
            final DeviceInfo d = snapshot.get(i);
            String name = d.isSelf ? (d.deviceName + " (This device)") : d.deviceName;
            String status = d.isActive ? "Playing" : (d.isSelf && isPlayingOnOtherDevice() ? "Muted" : "Available");

            android.widget.LinearLayout row = new android.widget.LinearLayout(activity);
            row.setOrientation(android.widget.LinearLayout.HORIZONTAL);
            row.setGravity(android.view.Gravity.CENTER_VERTICAL);
            row.setPadding(dp14, dp12, dp14, dp12);

            android.graphics.drawable.GradientDrawable rowBg = new android.graphics.drawable.GradientDrawable();
            rowBg.setCornerRadius(14 * density);
            rowBg.setColor(d.isActive ? 0x33FFD600 : 0x1AFFFFFF);
            rowBg.setStroke(Math.round(1 * density), d.isActive ? 0xAAFFD600 : 0x26FFFFFF);
            row.setBackground(rowBg);

            android.widget.TextView tvName = new android.widget.TextView(activity);
            tvName.setText(name);
            tvName.setTextColor(android.graphics.Color.WHITE);
            tvName.setTextSize(14f);
            tvName.setTypeface(tvName.getTypeface(), d.isActive ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            row.addView(tvName, new android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            android.widget.TextView tvStatus = new android.widget.TextView(activity);
            tvStatus.setText(status);
            tvStatus.setTextSize(12f);
            tvStatus.setTextColor(d.isActive ? 0xFFFFD600 : 0xAAFFFFFF);
            tvStatus.setTypeface(tvStatus.getTypeface(), android.graphics.Typeface.BOLD);
            row.addView(tvStatus);

            row.setOnClickListener(v -> {
                transferPlaybackTo(d.deviceId);
                dialog.dismiss();
            });

            android.widget.LinearLayout.LayoutParams rlp = new android.widget.LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            );
            rlp.bottomMargin = dp8;
            box.addView(row, rlp);
        }

        android.widget.LinearLayout actions = new android.widget.LinearLayout(activity);
        actions.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        actions.setGravity(android.view.Gravity.END);
        actions.setPadding(0, dp8, 0, 0);

        android.widget.TextView btnClose = new android.widget.TextView(activity);
        btnClose.setText("Close");
        btnClose.setTextColor(android.graphics.Color.BLACK);
        btnClose.setTextSize(13.5f);
        btnClose.setTypeface(btnClose.getTypeface(), android.graphics.Typeface.BOLD);
        btnClose.setGravity(android.view.Gravity.CENTER);
        btnClose.setPadding(dp16, dp8, dp16, dp8);
        android.graphics.drawable.GradientDrawable closeBg = new android.graphics.drawable.GradientDrawable();
        closeBg.setColor(0xFFFFD600);
        closeBg.setCornerRadius(20 * density);
        btnClose.setBackground(closeBg);
        btnClose.setOnClickListener(v -> dialog.dismiss());
        actions.addView(btnClose, new android.widget.LinearLayout.LayoutParams(
                Math.round(96 * density),
                Math.round(38 * density)
        ));
        box.addView(actions);

        dialog.show();
    }

    private boolean isSuppressed() {
        return System.currentTimeMillis() < suppressPushUntilMs;
    }

    private void suppressFor(long ms) {
        suppressPushUntilMs = System.currentTimeMillis() + ms;
    }

    private void tick() {
        MusicEngine eng = engine;
        if (eng == null || eng.getMusic() == null) return;
        try {
            long nowMs = System.currentTimeMillis();
            if (!isSuppressed()) {
                Metadata meta = eng.getMusic().getCurrentMetadata();
                boolean curPlaying = eng.getMusic().isPlaying();
                long curPos = eng.getMusic().getPrecisePositionMs();
                long durMs = (meta != null) ? meta.getDurationMs() : 0;
                String curTitle = (meta != null && meta.getTitle() != null) ? meta.getTitle() : "";
                String curQueueSig = queueSignature(eng.getQueue() != null ? eng.getQueue().getActiveQueue() : null);
                long elapsed = Math.max(0, nowMs - lastLocalCheckMs);

                long expectedPos = lastLocalPlaying ? (lastLocalPosMs + elapsed) : lastLocalPosMs;
                boolean manualSeek = curTitle.equals(lastLocalTitle) && Math.abs(curPos - expectedPos) > 2200;
                boolean stateChanged = !curTitle.equals(lastLocalTitle) || (curPlaying != lastLocalPlaying) || !curQueueSig.equals(lastLocalQueueSig);

                if (manualSeek || stateChanged) {
                    if (!curPlaying && lastLocalTitle.isEmpty()) {
                        lastLocalTitle = curTitle;
                        lastLocalPlaying = false;
                        lastLocalPosMs = curPos;
                        lastLocalQueueSig = curQueueSig;
                    } else {
                        lastLocalTitle = curTitle;
                        lastLocalPlaying = curPlaying;
                        lastLocalPosMs = curPos;
                        lastLocalQueueSig = curQueueSig;
                        lastLocalActionMs = nowMs;
                        pendingPush = true;
                    }
                } else {
                    lastLocalPosMs = curPos;
                    if (curPlaying && !isPlayingOnOtherDevice() && nowMs - lastPushMs >= 3000L) {
                        pendingPush = true;
                    }
                }
            }
            lastLocalCheckMs = nowMs;

            if (pendingPush) {
                pendingPush = false;
                String activeToPush = pendingActiveDeviceId;
                pendingActiveDeviceId = null;
                Metadata meta = eng.getMusic().getCurrentMetadata();
                boolean curPlaying = eng.getMusic().isPlaying();
                long curPos = eng.getMusic().getPrecisePositionMs();
                long durMs = (meta != null) ? meta.getDurationMs() : 0;
                pushState(meta, curPos, durMs, curPlaying, activeToPush);
            } else {
                pullAndApply(eng);
            }
        } catch (Exception e) {
            Log.w(TAG, "tick: " + e.getMessage());
        }
    }

    private String getActiveUserKey() {
        SharedPreferences authPrefs = ctx.getSharedPreferences("musify_prefs", Context.MODE_PRIVATE);
        String email = authPrefs.getString("user_email", null);
        if (email != null && !email.trim().isEmpty()) {
            return email.trim().toLowerCase(java.util.Locale.US);
        }
        return userKey;
    }

    private void pushState(Metadata meta, long posMs, long durMs, boolean isPlaying, String activeOverride) {
        try {
            JSONObject body = new JSONObject();
            body.put("userKey", getActiveUserKey());
            body.put("title", meta != null ? meta.getTitle() : "");
            body.put("artist", meta != null ? meta.getArtist() : "");
            body.put("album", meta != null ? meta.getAlbum() : "");
            body.put("positionMs", posMs);
            body.put("durationMs", durMs);
            body.put("isPlaying", isPlaying);
            body.put("deviceId", deviceId);
            body.put("deviceName", deviceName);
            body.put("clientType", "android");
            if (activeOverride != null && !activeOverride.isEmpty()) {
                body.put("activeDeviceId", activeOverride);
            }
            JSONArray qArr = new JSONArray();
            MusicEngine eng = this.engine;
            if (eng != null && eng.getQueue() != null) {
                List<Metadata> qList = eng.getQueue().getActiveQueue();
                if (qList != null) {
                    for (int i = 0; i < qList.size() && qArr.length() < 200; i++) {
                        Metadata qm = qList.get(i);
                        if (qm == null || qm.getTitle() == null || qm.getTitle().isEmpty()) continue;
                        JSONObject qo = new JSONObject();
                        qo.put("title", qm.getTitle());
                        qo.put("artist", qm.getArtist() != null ? qm.getArtist() : "");
                        qo.put("album", qm.getAlbum() != null ? qm.getAlbum() : "");
                        qArr.put(qo);
                    }
                }
            }
            body.put("queue", qArr);
            JSONObject resp = postJson(SYNC_URL, body);
            if (resp != null) {
                lastPushMs = System.currentTimeMillis();
                JSONObject st = resp.optJSONObject("state");
                if (st != null) {
                    String ua = st.optString("updatedAt", "");
                    if (!ua.isEmpty()) lastAppliedUpdatedAt = ua;
                    applyActiveDeviceMute(engine, st.optString("activeDeviceId", ""));
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "push: " + e.getMessage());
        }
    }

    private void applyActiveDeviceMute(MusicEngine eng, String remoteActiveId) {
        activeDeviceId = remoteActiveId != null ? remoteActiveId : "";
        boolean muteSelf = !activeDeviceId.isEmpty() && !deviceId.equals(activeDeviceId);
        if (eng != null && eng.getMusic() != null) {
            eng.getMusic().setRemoteMuted(muteSelf);
        }
    }

    private void pullAndApply(MusicEngine eng) {
        try {
            String url = SYNC_URL
                    + "?user=" + URLEncoder.encode(getActiveUserKey(), "UTF-8")
                    + "&deviceId=" + URLEncoder.encode(deviceId, "UTF-8")
                    + "&deviceName=" + URLEncoder.encode(deviceName, "UTF-8")
                    + "&clientType=android";
            JSONObject resp = get(url);
            if (resp == null) return;

            JSONObject state = resp.optJSONObject("state");
            String remoteActiveId = state != null ? state.optString("activeDeviceId", "") : "";

            JSONArray devsArr = resp.optJSONArray("devices");
            if (devsArr != null) {
                List<DeviceInfo> list = new ArrayList<>();
                boolean hasSelf = false;
                for (int i = 0; i < devsArr.length(); i++) {
                    JSONObject item = devsArr.optJSONObject(i);
                    if (item == null) continue;
                    String dId = item.optString("deviceId", "");
                    if (dId.isEmpty()) continue;
                    String dName = item.optString("deviceName", dId);
                    String dType = item.optString("clientType", "desktop");
                    boolean isSelf = deviceId.equals(dId);
                    if (isSelf) hasSelf = true;
                    boolean isActive = !remoteActiveId.isEmpty() ? dId.equals(remoteActiveId) : item.optBoolean("isActive", false);
                    list.add(new DeviceInfo(dId, dName, dType, isSelf, isActive));
                }
                if (!hasSelf) {
                    list.add(0, new DeviceInfo(deviceId, deviceName, "android", true, remoteActiveId.isEmpty() || deviceId.equals(remoteActiveId)));
                }
                connectedDevices = Collections.unmodifiableList(list);
                applyActiveDeviceMute(eng, remoteActiveId);
                notifyDevicesChanged();
            }

            if (state == null) return;
            if (pendingPush || isSuppressed()) return;
            if (System.currentTimeMillis() - lastLocalActionMs < LOCAL_ACTION_GRACE_MS) return;

            String remoteDeviceId = state.optString("deviceId", "");
            if (deviceId.equals(remoteDeviceId)) return;

            boolean remotePlaying = state.optBoolean("isPlaying", false);
            long remotePos = state.optLong("positionMs", 0);
            String title = state.optString("title", "");
            String updatedAt = state.optString("updatedAt", "");
            if (title.isEmpty()) return;
            if (!updatedAt.isEmpty() && updatedAt.equals(lastAppliedUpdatedAt)) return;
            lastAppliedUpdatedAt = updatedAt;

            Metadata current = eng.getMusic().getCurrentMetadata();
            boolean sameTrack = current != null && current.getTitle() != null && title.equalsIgnoreCase(current.getTitle());

            java.util.List<xime.media.entity.TrackEntity> all =
                    xime.media.database.MusicDatabase.getDatabase(ctx).trackDao().getAllTracksSync();
            final List<Metadata> syncedQueue = new ArrayList<>();
            JSONArray qArr = state.optJSONArray("queue");
            if (qArr != null && all != null) {
                for (int i = 0; i < qArr.length(); i++) {
                    JSONObject qo = qArr.optJSONObject(i);
                    if (qo == null) continue;
                    String qTitle = qo.optString("title", "");
                    String qArtist = qo.optString("artist", "");
                    if (qTitle.isEmpty()) continue;
                    xime.media.entity.TrackEntity qMatch = findTrack(all, qTitle, qArtist);
                    if (qMatch != null) {
                        syncedQueue.add(eng.convertToMetadata(qMatch));
                    }
                }
            }

            if (!sameTrack) {
                String remoteArtist = state.optString("artist", "");
                xime.media.entity.TrackEntity match = all != null ? findTrack(all, title, remoteArtist) : null;
                if (match == null) return;
                final Metadata targetMeta = eng.convertToMetadata(match);
                final String matchedTitle = match.getTitle() != null ? match.getTitle() : title;
                new Handler(Looper.getMainLooper()).post(() -> {
                    if (pendingPush) return;
                    suppressFor(2500);
                    lastLocalTitle = matchedTitle;
                    lastLocalPlaying = remotePlaying;
                    lastLocalPosMs = remotePos;
                    lastLocalQueueSig = !syncedQueue.isEmpty() ? queueSignature(syncedQueue) : lastLocalQueueSig;
                    lastLocalCheckMs = System.currentTimeMillis();
                    try {
                        if (!syncedQueue.isEmpty() && eng.getQueue() != null) {
                            int idx = findQueueIndex(syncedQueue, matchedTitle);
                            eng.getQueue().setShuffleEnabledSilently(false);
                            eng.getQueue().setPlaylist(syncedQueue, "Synced");
                            if (idx >= 0) eng.getQueue().jumpTo(idx);
                            eng.play(idx >= 0 ? syncedQueue.get(idx) : targetMeta);
                        } else {
                            eng.play(targetMeta);
                        }
                        if (remotePos > 2500) eng.getMusic().seekTo(remotePos);
                        if (!remotePlaying && eng.getMusic().isPlaying()) eng.togglePlayback();
                    } catch (Exception ignored) {}
                });
                return;
            }

            if (!syncedQueue.isEmpty() && eng.getQueue() != null) {
                List<Metadata> curQ = eng.getQueue().getActiveQueue();
                boolean qDiff = curQ == null || curQ.size() != syncedQueue.size();
                if (!qDiff) {
                    for (int i = 0; i < curQ.size(); i++) {
                        String a = curQ.get(i).getTitle() != null ? curQ.get(i).getTitle() : "";
                        String b = syncedQueue.get(i).getTitle() != null ? syncedQueue.get(i).getTitle() : "";
                        if (!a.equalsIgnoreCase(b)) { qDiff = true; break; }
                    }
                }
                if (qDiff) {
                    final String curTitleStr = current.getTitle();
                    new Handler(Looper.getMainLooper()).post(() -> {
                        try {
                            suppressFor(1000);
                            lastLocalQueueSig = queueSignature(syncedQueue);
                            int idx = findQueueIndex(syncedQueue, curTitleStr);
                            eng.getQueue().setShuffleEnabledSilently(false);
                            eng.getQueue().setPlaylist(syncedQueue, "Synced");
                            if (idx >= 0) eng.getQueue().jumpTo(idx);
                        } catch (Exception ignored) {}
                    });
                }
            }

            long localPos = eng.getMusic().getPrecisePositionMs();
            boolean localPlaying = eng.getMusic().isPlaying();
            boolean needSeek = Math.abs(localPos - remotePos) > 2500;
            boolean needToggle = (remotePlaying != localPlaying);
            if (!needSeek && !needToggle) return;

            new Handler(Looper.getMainLooper()).post(() -> {
                if (pendingPush) return;
                suppressFor(1200);
                lastLocalTitle = current.getTitle();
                lastLocalPlaying = remotePlaying;
                lastLocalPosMs = needSeek ? remotePos : eng.getMusic().getPrecisePositionMs();
                lastLocalCheckMs = System.currentTimeMillis();
                try {
                    if (needSeek) eng.getMusic().seekTo(remotePos);
                    if (remotePlaying != eng.getMusic().isPlaying()) eng.togglePlayback();
                } catch (Exception ignored) {}
            });
        } catch (Exception e) {
            Log.w(TAG, "pull: " + e.getMessage());
        }
    }

    private static String queueSignature(List<Metadata> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        int lim = Math.min(list.size(), 200);
        for (int i = 0; i < lim; i++) {
            if (i > 0) sb.append('|');
            Metadata m = list.get(i);
            sb.append(m != null && m.getTitle() != null ? m.getTitle() : "");
        }
        return sb.toString();
    }

    private static xime.media.entity.TrackEntity findTrack(
            List<xime.media.entity.TrackEntity> all, String title, String artist) {
        if (artist != null && !artist.isEmpty()) {
            for (xime.media.entity.TrackEntity tr : all) {
                if (tr.getTitle() != null && tr.getTitle().equalsIgnoreCase(title)
                        && tr.getArtist() != null && tr.getArtist().equalsIgnoreCase(artist)) {
                    return tr;
                }
            }
        }
        for (xime.media.entity.TrackEntity tr : all) {
            if (tr.getTitle() != null && tr.getTitle().equalsIgnoreCase(title)) {
                return tr;
            }
        }
        return null;
    }

    private static int findQueueIndex(List<Metadata> list, String title) {
        if (title == null) return -1;
        for (int i = 0; i < list.size(); i++) {
            String t = list.get(i).getTitle();
            if (t != null && t.equalsIgnoreCase(title)) return i;
        }
        return -1;
    }

    private static JSONObject postJson(String urlStr, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);
        conn.setDoOutput(true);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(body.toString().getBytes("utf-8"));
        }
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            Log.w(TAG, "POST HTTP " + code);
            conn.disconnect();
            return null;
        }
        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "utf-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        conn.disconnect();
        return sb.length() > 0 ? new JSONObject(sb.toString()) : null;
    }

    private static JSONObject get(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            conn.disconnect();
            return null;
        }
        BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), "utf-8"));
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = br.readLine()) != null) sb.append(line);
        conn.disconnect();
        return new JSONObject(sb.toString());
    }
}
