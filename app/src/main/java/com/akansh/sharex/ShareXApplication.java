package com.akansh.sharex;

import android.app.Application;

public class ShareXApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        com.akansh.sharex.server.TransferStats.initialize(this);
        new Thread(() -> new com.akansh.sharex.common.PrivateSelection(this).reclaimOrphans(),
                "ShareX-SelectionCleanup").start();
        new Thread(() -> com.akansh.sharex.server.UploadStorage.reclaimAbandoned(this),
                "ShareX-UploadCleanup").start();
    }
}
