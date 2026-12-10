package com.xoeris.android.app.musify.optimization;

import android.util.Log;
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.core.Observable;
import io.reactivex.rxjava3.disposables.CompositeDisposable;
import io.reactivex.rxjava3.disposables.Disposable;
import io.reactivex.rxjava3.schedulers.Schedulers;
import io.reactivex.rxjava3.subjects.BehaviorSubject;
import io.reactivex.rxjava3.subjects.PublishSubject;
import java.util.List;
import java.util.concurrent.TimeUnit;

/* ReactiveStreamManager restoration. */
public class ReactiveStreamManager {
    private static final String TAG = "ReactiveStreamManager";
    private static ReactiveStreamManager instance;
    private final CompositeDisposable compositeDisposable = new CompositeDisposable();
    private final BehaviorSubject<String> querySubject = BehaviorSubject.create();

    private ReactiveStreamManager() {}

    public static synchronized ReactiveStreamManager getInstance() {
        if (instance == null) instance = new ReactiveStreamManager();
        return instance;
    }

    public void add(Disposable d) { compositeDisposable.add(d); }
    public void clear() { compositeDisposable.clear(); }
    
    public void shutdown() {
        compositeDisposable.dispose();
        Log.d(TAG, "Reactive streams shut down");
    }
}

