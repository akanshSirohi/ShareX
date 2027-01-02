package com.akansh.sharex.ui;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.os.LocaleListCompat;
import androidx.fragment.app.Fragment;
import com.akansh.sharex.R;
import com.akansh.sharex.common.AppLanguages;
import com.akansh.sharex.common.Constants;
import com.akansh.sharex.common.Utils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class SettingsFragment extends Fragment {
    private static final String PENDING_WEB_ACCESS_MODE = "pending_web_access_mode";
    private static final int[] WEB_ACCESS_LABELS = {
            R.string.web_access_require_approval, R.string.web_access_read_only, R.string.web_access_full
    };
    private int pendingWebAccessMode = Constants.WEB_ACCESS_APPROVAL_REQUIRED;
    private final ActivityResultLauncher<Intent> confirmWebAccessChange =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                int mode = pendingWebAccessMode;
                pendingWebAccessMode = Constants.WEB_ACCESS_APPROVAL_REQUIRED;
                if (result.getResultCode() == Activity.RESULT_OK && mode > currentWebAccessMode()) setWebAccessMode(mode);
            });

    public SettingsFragment() { super(R.layout.settings_view); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (state != null) pendingWebAccessMode = state.getInt(PENDING_WEB_ACCESS_MODE);
    }

    @Override public void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt(PENDING_WEB_ACCESS_MODE, pendingWebAccessMode);
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        super.onViewCreated(view, state);
        TextView current = view.findViewById(R.id.settings_language_current);
        LocaleListCompat selected = AppCompatDelegate.getApplicationLocales();
        current.setText(selected.isEmpty() ? getString(R.string.settings_language_system) : nativeName(selected.get(0)));
        view.findViewById(R.id.settings_language).setOnClickListener(clicked -> showLanguagePicker());
        updateWebAccessControls(view, currentWebAccessMode());
        view.findViewById(R.id.settings_web_access_mode).setOnClickListener(clicked -> showWebAccessModePicker());
        MaterialSwitch restrictModification = view.findViewById(R.id.sett_resMod_checkBox);
        restrictModification.setOnClickListener(clicked -> {
            new Utils(requireContext()).saveSetting(Constants.RESTRICT_MODIFY, restrictModification.isChecked());
            ((MainActivity) requireActivity()).restartServer();
        });
        view.findViewById(R.id.sett_card3).setOnClickListener(clicked -> restrictModification.performClick());
        ((MainActivity) requireActivity()).onSharingPageCreated(MainPagerAdapter.SETTINGS, view);
    }

    private int currentWebAccessMode() {
        int mode = new Utils(requireContext()).loadInt(Constants.WEB_ACCESS_MODE, Constants.WEB_ACCESS_APPROVAL_REQUIRED);
        return mode == Constants.WEB_ACCESS_READ_ONLY || mode == Constants.WEB_ACCESS_FULL
                ? mode : Constants.WEB_ACCESS_APPROVAL_REQUIRED;
    }

    private void setWebAccessMode(int mode) {
        new Utils(requireContext()).saveInt(Constants.WEB_ACCESS_MODE, mode);
        View view = getView();
        if (view != null) updateWebAccessControls(view, mode);
    }

    private void updateWebAccessControls(View view, int mode) {
        TextView summary = view.findViewById(R.id.settings_web_access_current);
        summary.setText(WEB_ACCESS_LABELS[mode]);
        boolean fullAccess = mode == Constants.WEB_ACCESS_FULL;
        MaterialSwitch restrictModification = view.findViewById(R.id.sett_resMod_checkBox);
        restrictModification.setChecked(new Utils(requireContext()).loadSetting(Constants.RESTRICT_MODIFY));
        restrictModification.setEnabled(!fullAccess);
        view.findViewById(R.id.sett_card3).setEnabled(!fullAccess);
        TextView restrictionSummary = view.findViewById(R.id.sett_subtitle3);
        restrictionSummary.setText(fullAccess ? R.string.web_access_full_disables_restrict_modify : R.string.sett_sub_title_6);
    }

    private void showWebAccessModePicker() {
        CharSequence[] labels = new CharSequence[WEB_ACCESS_LABELS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = getString(WEB_ACCESS_LABELS[i]);
        int current = currentWebAccessMode();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_web_access_mode)
                .setSingleChoiceItems(labels, current, (dialog, mode) -> {
                    dialog.dismiss();
                    if (mode > current) confirmWebAccessMode(mode);
                    else if (mode < current) setWebAccessMode(mode);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void confirmWebAccessMode(int mode) {
        int warning = mode == Constants.WEB_ACCESS_FULL ? R.string.web_access_full_warning : R.string.web_access_read_only_warning;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.web_access_warning_title)
                .setMessage(warning)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.web_access_allow_without_approval, (dialog, which) -> confirmScreenLock(mode))
                .show();
    }

    @SuppressWarnings("deprecation")
    private void confirmScreenLock(int mode) {
        KeyguardManager keyguard = requireContext().getSystemService(KeyguardManager.class);
        if (keyguard != null && !keyguard.isDeviceSecure()) {
            setWebAccessMode(mode);
            return;
        }
        Intent confirmation = keyguard == null ? null : keyguard.createConfirmDeviceCredentialIntent(
                getString(R.string.settings_web_access_mode), getString(R.string.web_access_screen_lock));
        if (confirmation != null) {
            try {
                pendingWebAccessMode = mode;
                confirmWebAccessChange.launch(confirmation);
                return;
            } catch (ActivityNotFoundException ignored) {
                pendingWebAccessMode = Constants.WEB_ACCESS_APPROVAL_REQUIRED;
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.web_access_screen_lock_unavailable)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void showLanguagePicker() {
        List<LocaleListCompat> choices = new ArrayList<>();
        List<CharSequence> labels = new ArrayList<>();
        choices.add(LocaleListCompat.getEmptyLocaleList());
        labels.add(getString(R.string.settings_language_system));
        for (String tag : AppLanguages.supportedTags(getResources())) {
            LocaleListCompat choice = LocaleListCompat.forLanguageTags(tag);
            choices.add(choice);
            labels.add(nativeName(choice.get(0)));
        }
        LocaleListCompat selected = AppCompatDelegate.getApplicationLocales();
        int checked = choices.indexOf(selected);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.settings_language)
                .setSingleChoiceItems(labels.toArray(new CharSequence[0]), checked, (dialog, index) -> {
                    dialog.dismiss();
                    AppCompatDelegate.setApplicationLocales(choices.get(index));
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private static String nativeName(Locale locale) {
        String name = locale.getDisplayName(locale);
        int first = Character.charCount(name.codePointAt(0));
        return name.substring(0, first).toUpperCase(locale) + name.substring(first);
    }
}
