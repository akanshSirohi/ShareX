package com.akansh.sharex.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import com.akansh.sharex.common.Constants;
import com.akansh.sharex.common.Utils;

/** Routes the Android launch screen to onboarding or the home screen. */
public class Splash extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Class<?> destination = new Utils(this).loadSetting(Constants.APP_LOAD_F1)
                ? MainActivity.class : IntroActivity.class;
        startActivity(new Intent(this, destination));
        finish();
    }
}
