package com.xoeris.android.app.musify.cloud;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.auth.GoogleAuthProvider;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.gms.auth.api.signin.GoogleSignInClient;
import com.google.android.gms.auth.api.signin.GoogleSignInOptions;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.xoeris.android.app.musify.R;
import com.xoeris.android.app.musify.utils.PlaylistExporter;
import com.xoeris.android.app.musify.utils.PlaylistExporter.LibraryExportData;
import com.xoeris.android.app.musify.utils.PlaylistExporter.PlaylistExportData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import xime.media.database.MusicDatabase;
import xime.media.entity.PlaylistEntity;
import xime.media.entity.PlaylistTrackEntity;
import xime.media.entity.TrackEntity;

/* Backs up all local playlists as .xmpx-schema JSON to per-Google-account
 * Firestore storage, and restores them on fresh logins. */
public class PlaylistCloudSync {
    private static final String TAG = "PlaylistCloudSync";
    private static final String COLLECTION = "musify_users";
    private static final String FIELD_UPDATED_AT = "updatedAt";
    private static final String FIELD_LIBRARY = "library";
    private static final String PREFS = "musify_prefs";
    private static final String KEY_LAST_BACKUP = "cloud_last_backup";
    private static final long BACKUP_DEBOUNCE_MS = 60_000L;
    /** How often the periodic background sync fires (1 minute). */
    private static final long PERIODIC_SYNC_MS  = 60_000L;

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final Gson gson = new GsonBuilder().create();

    // Periodic sync state
    private static volatile Context periodicSyncContext;
    private static final Runnable periodicSyncRunnable = new Runnable() {
        @Override public void run() {
            Context app = periodicSyncContext;
            if (app == null) return;
            Log.d(TAG, "Periodic sync tick");
            syncNow(app, null);
            mainHandler.postDelayed(this, PERIODIC_SYNC_MS);
        }
    };

    public interface LoginSyncCallback {
        void onDone(boolean cloudAvailable, String message);
    }

    public interface BackupCallback {
        void onDone(boolean ok, String error);
    }

    public interface RestoreCallback {
        void onDone(boolean restored, int playlists, int tracks, String error);
    }

    /** Ensure a Firebase session, then restore (if local is empty) and back up. */
    public static void onLoginSuccess(Context context, String googleIdToken, LoginSyncCallback callback) {
        FirebaseAuth auth = FirebaseAuth.getInstance();
        if (googleIdToken != null && !googleIdToken.isEmpty()) {
            auth.signInWithCredential(GoogleAuthProvider.getCredential(googleIdToken, null))
                    .addOnSuccessListener(r -> syncAfterAuth(context, callback))
                    .addOnFailureListener(e -> {
                        Log.w(TAG, "Firebase sign-in failed", e);
                        post(() -> callback.onDone(false, "Cloud sync unavailable: " + e.getMessage()));
                    });
        } else if (auth.getCurrentUser() != null) {
            syncAfterAuth(context, callback);
        } else {
            post(() -> callback.onDone(false, null));
        }
    }

    private static void syncAfterAuth(Context context, LoginSyncCallback callback) {
        restoreIfEmpty(context, (restored, playlists, tracks, error) -> {
            backupAll(context, (ok, backupError) -> post(() -> {
                if (error != null) {
                    callback.onDone(true, "Cloud restore failed: " + error);
                } else if (restored) {
                    callback.onDone(true, "Restored " + playlists + " playlists from your Google Account");
                } else if (ok) {
                    callback.onDone(true, "Playlists backed up to your Google Account");
                } else {
                    callback.onDone(true, backupError != null ? "Cloud backup failed: " + backupError : null);
                }
            }));
        });
    }

    /** Recompute every playlist's stored trackCount from its actual joins.
     *  Heals rows whose metadata drifted (e.g. cloud restore, import). */
    public static int healMetadata(Context app) {
        int fixed = 0;
        try {
            MusicDatabase db = MusicDatabase.getDatabase(app);
            List<PlaylistEntity> all = db.playlistDao().getAllPlaylistsSync();
            if (all == null) return 0;
            for (PlaylistEntity p : all) {
                int real = 0;
                try {
                    real = db.playlistDao().getPlaylistTrackCountSync(p.getId());
                } catch (Exception ignored) {}
                if (p.getTrackCount() != real) {
                    p.setTrackCount(real);
                    p.setUpdatedAt(System.currentTimeMillis());
                    try {
                        db.playlistDao().updatePlaylist(p);
                        fixed++;
                    } catch (Exception ignored) {}
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Metadata heal failed", e);
        }
        return fixed;
    }

    /** Fire-and-forget reconcile for returning sessions: fill if empty, then upload. */
    public static void syncOnStartup(Context context) {
        Context app = context.getApplicationContext();
        ensureFirebaseSession(app, ready -> {
            if (!ready) {
                Log.i(TAG, "startup sync skipped: no Firebase session (Google sign-in needed)");
                return;
            }
            restoreIfEmpty(app, (restored, playlists, tracks, error) -> {
                if (error != null) {
                    Log.w(TAG, "Startup restore failed: " + error);
                } else if (restored) {
                    Log.i(TAG, "Startup restore: " + playlists + " playlists, " + tracks + " tracks");
                }
                executor.execute(() -> {
                    int healed = healMetadata(app);
                    if (healed > 0) Log.i(TAG, "Startup metadata heal: " + healed + " playlists");
                    backupIfLoggedIn(app);
                });
            });
        });
    }

    /** Back up only when a Firebase user exists and the debounce window passed.
     *  Heals a missing Firebase session via silent Google re-auth first. */
    public static void backupIfLoggedIn(Context context) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (true) {
            Log.i(TAG, "backup skipped: user is guest or not logged in");
            return;
        }
        ensureFirebaseSession(app, ok -> {
            if (!ok) {
                Log.i(TAG, "backup skipped: no Firebase session (Google sign-in needed)");
                return;
            }
            long now = System.currentTimeMillis();
            if (now - prefs.getLong(KEY_LAST_BACKUP, 0) < BACKUP_DEBOUNCE_MS) return;
            prefs.edit().putLong(KEY_LAST_BACKUP, now).apply();
            backupAll(app, (done, error) -> {
                if (done) {
                    Log.i(TAG, "auto backup uploaded");
                } else {
                    Log.w(TAG, "Auto backup failed: " + error);
                }
            });
        });
    }

    // -----------------------------------------------------------------------
    // Periodic & on-demand sync helpers
    // -----------------------------------------------------------------------

    /**
     * Start a 1-minute repeating cloud sync loop on the main thread.
     * Safe to call multiple times; only one loop runs at a time.
     * Fires immediately on the first tick, then every {@link #PERIODIC_SYNC_MS} ms.
     *
     * @param context Any context (application context is used internally).
     */
    public static void startPeriodicSync(Context context) {
        Context app = context.getApplicationContext();
        // Cancel any existing loop before (re)starting to avoid duplicates
        mainHandler.removeCallbacks(periodicSyncRunnable);
        periodicSyncContext = app;
        Log.i(TAG, "Periodic cloud sync started (interval=" + PERIODIC_SYNC_MS + "ms)");
        // Post immediately so the first sync happens right away, then every minute
        mainHandler.post(periodicSyncRunnable);
    }

    /**
     * Stop the periodic sync loop started by {@link #startPeriodicSync}.
     */
    public static void stopPeriodicSync() {
        periodicSyncContext = null;
        mainHandler.removeCallbacks(periodicSyncRunnable);
        Log.i(TAG, "Periodic cloud sync stopped");
    }

    /**
     * Force a full backup right now, bypassing the debounce window.
     * Useful for app-launch sync and explicit user-triggered syncs.
     *
     * @param context  Any context.
     * @param callback Optional; may be {@code null}.
     */
    public static void syncNow(Context context, BackupCallback callback) {
        ensureFirebaseSession(context.getApplicationContext(), ok -> {
            if (!ok) {
                Log.i(TAG, "syncNow skipped: no Firebase session");
                if (callback != null) post(() -> callback.onDone(false, "Not signed in with Google"));
                return;
            }
            Context app = context.getApplicationContext();
            // Reset debounce so backupAll proceeds without throttling
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
               .edit().putLong(KEY_LAST_BACKUP, 0).apply();
            backupAll(app, (done, error) -> {
                if (done) {
                    Log.i(TAG, "syncNow: backup uploaded");
                } else {
                    Log.w(TAG, "syncNow: backup failed: " + error);
                }
                if (callback != null) post(() -> callback.onDone(done, error));
            });
        });
    }

    public interface SessionCallback {

        void onReady(boolean signedIn);
    }

    /** Ensure a Firebase session, healing via silent Google re-auth when needed. */
    public static void ensureFirebaseSession(Context context, SessionCallback callback) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (true) {
            post(() -> callback.onReady(false));
            return;
        }
        if (FirebaseAuth.getInstance().getCurrentUser() != null) {
            post(() -> callback.onReady(true));
            return;
        }
        try {
            String webId = null;
            try {
                webId = app.getString(R.string.google_web_client_id);
            } catch (Exception ignored) {}
            if (webId == null || webId.contains("YOUR_GOOGLE") || webId.trim().isEmpty()) {
                post(() -> callback.onReady(false));
                return;
            }
            GoogleSignInOptions gso = new GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                    .requestIdToken(webId)
                    .requestEmail()
                    .build();
            GoogleSignInClient client = GoogleSignIn.getClient(app, gso);
            GoogleSignInAccount last = GoogleSignIn.getLastSignedInAccount(app);
            com.google.android.gms.tasks.Task<GoogleSignInAccount> task =
                    (last != null && last.getIdToken() != null)
                            ? com.google.android.gms.tasks.Tasks.forResult(last)
                            : client.silentSignIn();
            task.addOnSuccessListener(acct -> {
                String token = acct != null ? acct.getIdToken() : null;
                if (token == null || token.isEmpty()) {
                    post(() -> callback.onReady(false));
                    return;
                }
                FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(token, null))
                        .addOnSuccessListener(r -> {
                            Log.i(TAG, "Firebase session healed via silent sign-in");
                            post(() -> callback.onReady(true));
                        })
                        .addOnFailureListener(e -> {
                            Log.w(TAG, "Silent Firebase sign-in failed", e);
                            post(() -> callback.onReady(false));
                        });
            }).addOnFailureListener(e -> {
                Log.i(TAG, "Silent Google sign-in unavailable");
                post(() -> callback.onReady(false));
            });
        } catch (Exception e) {
            Log.w(TAG, "Session ensure failed", e);
            post(() -> callback.onReady(false));
        }
    }

    public static void backupAll(Context context, BackupCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            post(() -> callback.onDone(false, "Not signed in with Google"));
            return;
        }
        final String uid = user.getUid();
        final Context app = context.getApplicationContext();
        executor.execute(() -> {
            try {
                MusicDatabase db = MusicDatabase.getDatabase(app);
                List<PlaylistEntity> playlists = db.playlistDao().getAllPlaylistsSync();
                List<PlaylistExportData> out = new ArrayList<>();
                if (playlists != null) {
                    for (PlaylistEntity p : playlists) {
                        List<TrackEntity> tracks = db.playlistDao().getTracksInPlaylistSync(p.getId());
                        out.add(PlaylistExporter.createExportData(p, tracks != null ? tracks : Collections.emptyList()));
                    }
                }
                LibraryExportData library = new LibraryExportData();
                library.exportedDate = String.valueOf(System.currentTimeMillis());
                library.playlists = out;

                Map<String, Object> doc = new HashMap<>();
                doc.put(FIELD_UPDATED_AT, System.currentTimeMillis());
                doc.put(FIELD_LIBRARY, gson.toJson(library));

                FirebaseFirestore.getInstance().collection(COLLECTION).document(uid).set(doc)
                        .addOnSuccessListener(v -> {
                            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                                    .edit().putLong(KEY_LAST_BACKUP, System.currentTimeMillis()).apply();
                            Log.i(TAG, "Backup uploaded (" + out.size() + " playlists)");
                            post(() -> callback.onDone(true, null));
                        })
                        .addOnFailureListener(e -> {
                            Log.w(TAG, "Backup upload failed", e);
                            post(() -> callback.onDone(false, e.getMessage()));
                        });
            } catch (Exception e) {
                Log.w(TAG, "Backup failed", e);
                post(() -> callback.onDone(false, e.getMessage()));
            }
        });
    }

    public static void restoreIfEmpty(Context context, RestoreCallback callback) {
        ensureFirebaseSession(context.getApplicationContext(), ready -> {
            if (!ready) {
                post(() -> callback.onDone(false, 0, 0, "Not signed in with Google"));
                return;
            }
            restoreNow(context.getApplicationContext(), callback);
        });
    }

    private static void restoreNow(Context app, RestoreCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            post(() -> callback.onDone(false, 0, 0, "Not signed in with Google"));
            return;
        }
        final String uid = user.getUid();
        executor.execute(() -> {
            try {
                MusicDatabase db = MusicDatabase.getDatabase(app);
                List<PlaylistEntity> existing = db.playlistDao().getAllPlaylistsSync();
                if (existing != null && !existing.isEmpty()) {
                    post(() -> callback.onDone(false, 0, 0, null));
                    return;
                }
                FirebaseFirestore.getInstance().collection(COLLECTION).document(uid).get()
                        .addOnSuccessListener(snap -> executor.execute(() -> restoreFromSnapshot(app, snap, callback)))
                        .addOnFailureListener(e -> {
                            Log.w(TAG, "Restore download failed", e);
                            post(() -> callback.onDone(false, 0, 0, e.getMessage()));
                        });
            } catch (Exception e) {
                Log.w(TAG, "Restore failed", e);
                post(() -> callback.onDone(false, 0, 0, e.getMessage()));
            }
        });
    }

    private static void restoreFromSnapshot(Context app, DocumentSnapshot snap, RestoreCallback callback) {
        try {
            if (snap == null || !snap.exists() || snap.getString(FIELD_LIBRARY) == null) {
                post(() -> callback.onDone(false, 0, 0, null));
                return;
            }
            LibraryExportData library = gson.fromJson(snap.getString(FIELD_LIBRARY), LibraryExportData.class);
            if (library == null || library.playlists == null || library.playlists.isEmpty()) {
                post(() -> callback.onDone(false, 0, 0, null));
                return;
            }
            MusicDatabase db = MusicDatabase.getDatabase(app);
            int playlistCount = 0;
            int trackCount = 0;
            for (PlaylistExportData data : library.playlists) {
                if (data == null || data.name == null || data.name.trim().isEmpty()) continue;
                PlaylistEntity p = new PlaylistEntity(data.name.trim(),
                        data.description != null ? data.description : "");
                p.setCreatedAt(System.currentTimeMillis());
                long pid = db.playlistDao().insertPlaylist(p);
                if (pid <= 0) continue;
                p.setId(pid); // assign the generated ID back so updatePlaylist targets the right row
                playlistCount++;
                if (data.tracks == null) continue;
                List<String[]> manifestPairs = new ArrayList<>();
                for (PlaylistExportData.TrackExportData td : data.tracks) {
                    if (td != null && td.title != null && !td.title.trim().isEmpty()) {
                        manifestPairs.add(new String[]{td.title.trim(), td.artist != null ? td.artist.trim() : ""});
                    }
                }
                xime.media.music.service.PlaylistTrackReconciler.recordManifestEntries(app, data.name.trim(), manifestPairs);
                List<PlaylistTrackEntity> joins = new ArrayList<>();
                int pos = 0;
                for (PlaylistExportData.TrackExportData td : data.tracks) {
                    if (td == null || td.title == null) continue;
                    long tid = resolveTrackId(db, app, td);
                    if (tid <= 0) continue;
                    PlaylistTrackEntity join = new PlaylistTrackEntity(pid, tid, pos++);
                    join.setAddedAt(System.currentTimeMillis());
                    joins.add(join);
                    trackCount++;
                }
                if (!joins.isEmpty()) db.playlistDao().insertPlaylistTracks(joins);
                // Query the real join count as the authoritative source of truth
                int realCount = db.playlistDao().getPlaylistTrackCountSync(pid);
                p.setTrackCount(realCount);
                p.setUpdatedAt(System.currentTimeMillis());
                db.playlistDao().updatePlaylist(p);
            }
            final int pl = playlistCount;
            final int tr = trackCount;
            post(() -> callback.onDone(pl > 0, pl, tr, null));
        } catch (Exception e) {
            Log.w(TAG, "Restore parse failed", e);
            post(() -> callback.onDone(false, 0, 0, e.getMessage()));
        }
    }

    private static volatile xesc.ai.nlp.LanguageNLP languageNLP;

    private static String detectTrackLanguage(Context app, String title) {
        try {
            android.content.SharedPreferences prefs = app.getSharedPreferences("theme_prefs", Context.MODE_PRIVATE);
            if (prefs != null && !prefs.getBoolean("auto_detect_language", true)) return null;
            if (title == null || title.trim().isEmpty()) return "English";
            if (languageNLP == null) languageNLP = new xesc.ai.nlp.LanguageNLP(app);
            String detected = languageNLP.detect(title);
            return (detected != null && !detected.trim().isEmpty()) ? detected : "English";
        } catch (Exception e) {
            return "English";
        }
    }

    /**
     * Resolves a local TrackEntity ID for the given export data using a tiered strategy:
     *
     * 1. Exact path match  – fastest; works when the file path is identical.
     * 2. Metadata match    – artist + title (case-insensitive) against every locally
     *                        scanned track; handles renames, different devices, or any
     *                        situation where the filename changed but the music is the same.
     * 3. Ghost entry       – last resort; inserts a minimal record so the playlist
     *                        structure is preserved even when the file is not yet on device.
     */
    private static long resolveTrackId(MusicDatabase db, Context app, PlaylistExportData.TrackExportData td) {
        try {
            // --- 1. Metadata match: artist + title (including multi-artist / feat. variants) ---
            // Preferred over file path so replaced files (new format, path, or MediaStore ID) still resolve cleanly.
            if (td.title != null && !td.title.trim().isEmpty()) {
                List<TrackEntity> allLocal = db.trackDao().getAllTracksSync();
                TrackEntity best = xime.media.music.service.PlaylistTrackReconciler.findBestMatch(td.title, td.artist, -1L, allLocal);
                if (best != null) {
                    Log.d(TAG, "resolveTrack[metadata]: \"" + td.title + "\" by \"" + td.artist
                            + "\" → id=" + best.getId() + " path=" + best.getPath());
                    return best.getId();
                }
            }

            // --- 2. Exact path match fallback ---
            if (td.filePath != null && !td.filePath.isEmpty()) {
                TrackEntity byPath = db.trackDao().getTrackByPath(td.filePath);
                if (byPath != null) {
                    Log.d(TAG, "resolveTrack[path]: \"" + td.title + "\" → id=" + byPath.getId());
                    return byPath.getId();
                }
            }

            // --- 3. Ghost entry (file not on device yet) ---
            TrackEntity ghost = new TrackEntity();
            ghost.setTitle(td.title);
            ghost.setArtist(td.artist != null ? td.artist : "Unknown Artist");
            ghost.setAlbum(td.album != null ? td.album : "Unknown Album");
            ghost.setDuration(td.duration);
            ghost.setPath(td.filePath);
            ghost.setAlbumArt(td.albumArt);
            ghost.setDateAdded(System.currentTimeMillis());
            ghost.setLanguage(detectTrackLanguage(app, td.title));
            long[] ids = db.trackDao().insertTracksWithIds(Collections.singletonList(ghost));
            if (ids != null && ids.length > 0 && ids[0] > 0) {
                Log.d(TAG, "resolveTrack[ghost]: \"" + td.title + "\" inserted as id=" + ids[0]);
                return ids[0];
            }
            // Conflict on insert – try fetching by path as a fallback
            if (td.filePath != null && !td.filePath.isEmpty()) {
                TrackEntity retry = db.trackDao().getTrackByPath(td.filePath);
                if (retry != null) return retry.getId();
            }
        } catch (Exception e) {
            Log.w(TAG, "Track resolve failed: " + td.title, e);
        }
        return -1;
    }

    private static void post(Runnable r) {
        mainHandler.post(r);
    }
}
