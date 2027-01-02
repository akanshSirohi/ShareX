package com.akansh.sharex.server;

import android.content.Context;
import com.akansh.sharex.R;

public class ThemesData {
    private final String[] displayList = { "Default", "Zen Inspired", "2077", "hex", "Purple Rain", "Light Green", "Claude +" };
    private final String[] prefixes = { "default", "zen", "2077", "hex", "purple-rain", "light-green", "claude-plus" };

    public String[] getDisplayList() { return displayList; }
    public String getDisplayItem(Context context, int idx) {
        int index = normalizeIndex(idx);
        if (index == 0) return context.getString(R.string.theme_default);
        if (index == 5) return context.getString(R.string.theme_light_green);
        return displayList[index];
    }
    public String getPrefix(int idx) { return prefixes[normalizeIndex(idx)]; }
    public int normalizeIndex(int idx) { return idx >= 0 && idx < displayList.length ? idx : 0; }
}
