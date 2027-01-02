package com.akansh.sharex.common;

import android.content.res.Resources;
import android.content.res.XmlResourceParser;

import com.akansh.sharex.R;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class AppLanguages {
    private AppLanguages() {}

    public static String[] supportedTags(Resources resources) {
        List<String> tags = new ArrayList<>();
        try (XmlResourceParser parser = resources.getXml(R.xml.locales_config)) {
            for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (event == XmlPullParser.START_TAG && "locale".equals(parser.getName())) {
                    tags.add(parser.getAttributeValue("http://schemas.android.com/apk/res/android", "name"));
                }
            }
        } catch (IOException | XmlPullParserException error) {
            throw new IllegalStateException("Cannot read app languages", error);
        }
        return tags.toArray(new String[0]);
    }
}
