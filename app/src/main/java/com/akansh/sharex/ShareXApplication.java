package com.akansh.sharex;

import android.app.Application;

import com.akansh.plugins.PluginsManager;
import com.akansh.sharex.common.PrivateSelection;
import com.akansh.sharex.server.TransferStats;
import com.akansh.sharex.server.UploadStorage;

public class ShareXApplication extends Application {
    @Override public void onCreate() {
        super.onCreate();
        TransferStats.initialize(this);
        PrivateSelection.markForExpiry(this);
        new Thread(() -> {
            UploadStorage.reclaimAbandoned(this);
            PluginsManager.reclaimTempFiles(this);
        }, "ShareX-TempCleanup").start();
    }
}
