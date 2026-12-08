package com.akansh.sharex;

import android.app.Application;

import com.akansh.sharex.common.PrivateSelection;
import com.akansh.sharex.server.TransferStats;
import com.akansh.sharex.server.UploadStorage;

public class ShareXApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        TransferStats.initialize(this);
        PrivateSelection.endSession(this);
        new Thread(() -> UploadStorage.reclaimAbandoned(this), "ShareX-UploadCleanup").start();
    }
}
