package com.akansh.sharex.common;

import com.akansh.sharex.BuildConfig;

public class Constants {
    public static final boolean DEBUG = true;
    public static final String LOG_TAG = "ASOFT";
    public static final String APP_LOAD_F1 = "app_load_f1";
    public static final String LOAD_HIDDEN_MEDIA = "load_hidden_media";
    public static final String RESTRICT_MODIFY = "restrict_modify";
    public static final String WEB_ACCESS_MODE = "web_access_mode";
    public static final int WEB_ACCESS_APPROVAL_REQUIRED = 0;
    public static final int WEB_ACCESS_READ_ONLY = 1;
    public static final int WEB_ACCESS_FULL = 2;
    public static final String PRIVATE_MODE = "private_mode";
    public static final String LOAD_APPS = "load_apps";
    public static final String SERVER_URL = "server_url";
    public static final String ASKED_BATTERY_OPT = "asked_battery_opt";
    public static final String SHOW_TRANSFER_GRAPH = "show_transfer_graph";
    public static final String WEB_INTERFACE_THEME = "web_interface_theme";
    public static final String SERVER_PORT = "server_port";
    public static final String SSL = "ssl";
    public static final String PLUGIN_DEV = "plugin_dev";
    public static final int SERVER_PORT_DEFAULT = 6060;
    public static final int SERVER_ON = 1;
    public static final int SERVER_OFF = 0;
    public static final int STORAGE_REQ_CODE = 1;
    public static final int CAMERA_REQ_CODE = 2;
    public static final int ITEM_TYPE_SENT = 0;
    public static final int ITEM_TYPE_RECEIVED = 1;
    public static final int DEVICE_TYPE_TEMP = 0;
    public static final int DEVICE_TYPE_PERMANENT = 1;
    public static final int DEVICE_TYPE_DENIED = -1;

    public static final String ACTION_STOP_SERVICE = "stop_server_service";
    public static final String ACTION_URL = "url";
    public static final String ACTION_MSG = "msg";
    public static final String ACTION_PROGRESS = "progress";
    public static final String ACTION_AUTH = "auth";
    public static final String ACTION_PLUGIN_AUTH = "plugin_auth";
    public static final String ACTION_UPDATE_UI_STOP = "update_ui_stop";
    public static final String ACTION_PRIVATE_SELECTION_CHANGED = "private_selection_changed";

    public static final String BROADCAST_SERVICE_TO_ACTIVITY = "service.to.activity.transfer";

    public static final String FEEDBACK_MAIL = "akanshsirohi18@gmail.com";
    public static final String PRIVACY_POLICY_URL = "https://akanshsirohi.github.io/sharex_privacy_policy.html";
    public static final String TELEGRAM_COMMUNITY_URL = "https://t.me/sharex_app";

    // WEB INTERFACE VERSION CONTROL
    public static final String OLD_DIR = "sharex_v2_1";
    public static final String NEW_DIR = BuildConfig.WEB_INTERFACE_DIR;
    public static final String WEB_INTERFACE_DIR = BuildConfig.WEB_INTERFACE_DIR;

    public static final String APPS_CONFIG = "apps.json";
}
