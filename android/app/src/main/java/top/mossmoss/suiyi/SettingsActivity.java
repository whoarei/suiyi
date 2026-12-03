package top.mossmoss.suiyi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.security.GeneralSecurityException;
import java.security.ProviderException;

public final class SettingsActivity extends Activity {
    private static final int ALLOW_INSTALL = 1;
    private static final int INSTALL_UPDATE = 2;
    private final UiRequest request = new UiRequest();
    private final UiRequest updateRequest = new UiRequest();
    private EditText address;
    private EditText model;
    private EditText key;
    private Switch demo;
    private Switch quick;
    private CheckBox clearKey;
    private Button load;
    private Button test;
    private Button primaryButton;
    private Button otherButton;
    private TextView status;
    private LinearLayout apiFields;
    private TextView demoNote;
    private Button updateButton;
    private TextView updateStatus;
    private File updateApk;
    private TranslationSettings saved;
    private TranslationGuidance defaults;
    private Language primary;
    private Language other;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        saved = new TranslationSettings(this);
        defaults = state == null ? saved.defaults : TranslationGuidance.fromChoices(state.getString("choices", saved.defaults.encodeChoices()));
        primary = Language.fromCode(state == null ? "" : state.getString("primary"), saved.primary);
        other = Language.fromCode(state == null ? "" : state.getString("other"), saved.other);
        NativeUi.Page page = NativeUi.page(this);
        page.header().addView(NativeUi.button(this, R.string.back, false, view -> finish()));
        NativeUi.fill(page.header(), NativeUi.title(this, R.string.settings, 24));
        page.header().addView(NativeUi.button(this, R.string.save, true, view -> save()));

        LinearLayout preferences = NativeUi.card(page.body());
        primaryButton = languageRow(preferences, R.string.primary_language, true);
        otherButton = languageRow(preferences, R.string.other_language, false);
        addNote(preferences, R.string.language_rule);
        preferences.addView(NativeUi.button(this, R.string.default_options, false, view ->
                GuidanceDialog.show(this, saved, defaults, false, next -> defaults = next)));
        quick = new Switch(this);
        quick.setText(R.string.quick_mode);
        quick.setMinHeight(NativeUi.dp(this, 48));
        quick.setChecked(state == null ? saved.quick : state.getBoolean("quick", saved.quick));
        preferences.addView(quick);
        addNote(preferences, R.string.quick_note);

        LinearLayout service = NativeUi.card(page.body());
        service.addView(NativeUi.title(this, R.string.service, 20));
        demo = new Switch(this);
        demo.setText(R.string.demo_enabled);
        demo.setMinHeight(NativeUi.dp(this, 48));
        demo.setChecked(state == null ? saved.demo : state.getBoolean("demo", saved.demo));
        service.addView(demo);
        demoNote = addNote(service, R.string.demo_instructions);
        apiFields = NativeUi.column(this);
        service.addView(apiFields);
        address = addInput(apiFields, R.string.api_address, InputType.TYPE_TEXT_VARIATION_URI);
        address.setText(state == null ? saved.address : state.getString("address", saved.address));
        model = addInput(apiFields, R.string.api_model, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        model.setText(state == null ? saved.model : state.getString("model", saved.model));
        key = addInput(apiFields, R.string.api_key, InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (Build.VERSION.SDK_INT >= 26) {
            key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        clearKey = new CheckBox(this);
        clearKey.setText(R.string.clear_key);
        apiFields.addView(clearKey);
        addNote(apiFields, R.string.api_note);
        LinearLayout actions = NativeUi.row(this);
        load = NativeUi.button(this, R.string.load_models, false, view -> inspect(false));
        test = NativeUi.button(this, R.string.test_connection, false, view -> inspect(true));
        NativeUi.fill(actions, load);
        NativeUi.fill(actions, test);
        apiFields.addView(actions);
        status = NativeUi.text(this, 14, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        service.addView(status);

        TextView instructions = addNote(page.body(), R.string.instructions);
        instructions.setPadding(0, 0, 0, NativeUi.dp(this, 12));
        TextView version = NativeUi.text(this, 13, true);
        try {
            version.setText(getString(R.string.about_version,
                    getPackageManager().getPackageInfo(getPackageName(), 0).versionName));
        } catch (PackageManager.NameNotFoundException ignored) {
            version.setText(R.string.app_name);
        }
        LinearLayout versionRow = NativeUi.row(this);
        NativeUi.fill(versionRow, version);
        updateButton = NativeUi.button(this, R.string.check_update, false, view -> checkOrInstallUpdate());
        versionRow.addView(updateButton);
        page.body().addView(versionRow);
        updateStatus = NativeUi.text(this, 14, true);
        updateStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.body().addView(updateStatus);
        if (state != null) {
            updateApk = AndroidUpdate.cachedApk(this, state.getString("updateApk"));
            if (updateApk != null && updateApk.isFile()) {
                updateButton.setText(R.string.install_update);
                updateStatus.setText(R.string.update_downloaded);
            }
        }

        TextWatcher watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            public void onTextChanged(CharSequence text, int start, int before, int count) { draftChanged(); }
            public void afterTextChanged(Editable text) {}
        };
        address.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            public void onTextChanged(CharSequence text, int start, int before, int count) {
                if (key.length() != 0) {
                    key.setText("");
                }
                draftChanged();
            }
            public void afterTextChanged(Editable text) {}
        });
        model.addTextChangedListener(watcher);
        key.addTextChangedListener(watcher);
        clearKey.setOnCheckedChangeListener((button, checked) -> draftChanged());
        demo.setOnCheckedChangeListener((button, checked) -> draftChanged());
        draftChanged();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("choices", defaults.encodeChoices());
        out.putString("address", address.getText().toString());
        out.putString("model", model.getText().toString());
        out.putString("primary", primary.code);
        out.putString("other", other.code);
        out.putBoolean("demo", demo.isChecked());
        out.putBoolean("quick", quick.isChecked());
        if (updateApk != null) {
            out.putString("updateApk", updateApk.getName());
        }
    }

    @Override
    protected void onStop() {
        if (request.running()) {
            draftChanged();
        }
        if (updateRequest.running()) {
            updateRequest.cancel();
            showUpdateStatus("");
        }
        super.onStop();
    }

    private void checkOrInstallUpdate() {
        if (updateApk != null && updateApk.isFile()) {
            installUpdate();
            return;
        }
        updateApk = null;
        updateButton.setText(R.string.check_update);
        updateButton.setEnabled(false);
        updateStatus.setText(R.string.update_checking);
        updateRequest.start(() -> AndroidUpdate.check(getApplicationContext()), release -> {
            if (release == null) {
                showUpdateStatus(getText(R.string.update_current));
                return;
            }
            showUpdateStatus("");
            new AlertDialog.Builder(this)
                    .setTitle(getString(R.string.update_found, release.version()))
                    .setMessage(R.string.update_download_prompt)
                    .setPositiveButton(R.string.update_download_install, (dialog, choice) -> downloadUpdate(release))
                    .setNegativeButton(R.string.cancel, null).show();
        }, this::showUpdateFailure, 20000);
    }

    private void downloadUpdate(AndroidUpdate.Release release) {
        updateButton.setEnabled(false);
        updateStatus.setText(R.string.update_downloading);
        updateRequest.start(() -> AndroidUpdate.download(getApplicationContext(), release), apk -> {
            updateApk = apk;
            updateButton.setText(R.string.install_update);
            showUpdateStatus(getText(R.string.update_downloaded));
            installUpdate();
        }, this::showUpdateFailure, 180000);
    }

    @SuppressWarnings("deprecation")
    private void installUpdate() {
        if (updateApk == null || !updateApk.isFile()) {
            updateApk = null;
            updateButton.setText(R.string.check_update);
            showUpdateStatus(getText(R.string.update_file_missing));
            return;
        }
        if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(this).setTitle(R.string.update_permission_title)
                    .setMessage(R.string.update_permission_message)
                    .setPositiveButton(R.string.update_open_settings, (dialog, choice) -> openInstallSettings())
                    .setNegativeButton(R.string.cancel, null).show();
            return;
        }
        Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".updates", updateApk);
        Intent install = new Intent(Intent.ACTION_INSTALL_PACKAGE, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .putExtra(Intent.EXTRA_RETURN_RESULT, true);
        try {
            startActivityForResult(install, INSTALL_UPDATE);
        } catch (ActivityNotFoundException | SecurityException exception) {
            showUpdateStatus(getText(R.string.update_install_failed));
        }
    }

    @android.annotation.TargetApi(26)
    @SuppressWarnings("deprecation")
    private void openInstallSettings() {
        try {
            startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", getPackageName(), null)), ALLOW_INSTALL);
        } catch (ActivityNotFoundException | SecurityException exception) {
            showUpdateStatus(getText(R.string.update_install_failed));
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == ALLOW_INSTALL && Build.VERSION.SDK_INT >= 26) {
            if (getPackageManager().canRequestPackageInstalls()) {
                installUpdate();
            } else {
                showUpdateStatus(getText(R.string.update_permission_message));
            }
        } else if (requestCode == INSTALL_UPDATE && resultCode == RESULT_OK && updateApk != null) {
            updateApk.delete();
            updateApk = null;
            updateButton.setText(R.string.check_update);
            showUpdateStatus("");
        } else if (requestCode == INSTALL_UPDATE && resultCode == RESULT_FIRST_USER) {
            showUpdateStatus(getText(R.string.update_install_rejected));
        }
    }

    private void showUpdateFailure(UiRequest.Failure failure) {
        showUpdateStatus(failure.message(this));
    }

    private void showUpdateStatus(CharSequence message) {
        updateButton.setEnabled(true);
        updateStatus.setText(message);
    }

    private void inspect(boolean connectionTest) {
        Draft draft = readDraft(connectionTest);
        if (draft == null) {
            return;
        }
        load.setEnabled(false);
        test.setEnabled(false);
        status.setText(connectionTest ? R.string.testing_connection : R.string.loading_models);
        if (connectionTest) {
            testSample(draft, false);
        } else {
            request.start(() -> TranslationClient.models(profile(draft)), models -> {
                setIdle();
                if (models.isEmpty()) {
                    status.setText(R.string.empty_models);
                } else {
                    status.setText("");
                    String[] items = models.toArray(new String[0]);
                    new AlertDialog.Builder(this).setTitle(R.string.api_model)
                            .setItems(items, (dialog, index) -> model.setText(items[index]))
                            .setNegativeButton(R.string.cancel, null).show();
                }
            }, this::showFailure, 15000);
        }
    }

    private void testSample(Draft draft, boolean multiline) {
        String sample = multiline ? draft.other.sample + "\n\n" + draft.other.sample : draft.primary.sample;
        request.startTranslation(sample, draft.model, (timing, signal) ->
                TranslationClient.translate(profile(draft), sample, "", timing, signal), result -> {
            if (multiline) {
                setIdle();
                status.setText(R.string.connection_ok);
            } else {
                testSample(draft, true);
            }
        }, this::showFailure, () -> status.setText(R.string.still_testing));
    }

    private TranslationClient.Profile profile(Draft draft) throws TranslationClient.TranslationFailure {
        return TranslationClient.resolveProfile(this, draft.previous, draft.address, draft.model,
                draft.key, draft.clearKey, draft.primary, draft.other);
    }

    private void save() {
        Draft draft = demo.isChecked()
                ? new Draft(saved, saved.address, saved.model, "", false, primary, other)
                : readDraft(true);
        if (draft == null) {
            return;
        }
        request.cancel();
        setIdle();
        try {
            if (saved.save(demo.isChecked(), quick.isChecked(), draft.address, draft.model,
                    primary, other, draft.key, draft.clearKey, defaults)) {
                saved = new TranslationSettings(this);
                key.setText("");
                clearKey.setChecked(false);
                draftChanged();
                Toast.makeText(this, R.string.saved, Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (GeneralSecurityException | ProviderException ignored) {
            // The credentials are never written unencrypted.
        }
        status.setText(R.string.save_failed);
    }

    private Draft readDraft(boolean requireModel) {
        String endpoint;
        try {
            endpoint = TranslationSettings.normalizeAddress(this, address.getText().toString().trim());
        } catch (IllegalArgumentException exception) {
            address.setError(getString(R.string.invalid_address));
            address.requestFocus();
            return null;
        }
        String modelName = model.getText().toString().trim();
        if (requireModel && !TranslationSettings.validModel(modelName)) {
            model.setError(getString(R.string.invalid_model));
            model.requestFocus();
            return null;
        }
        String newKey = clearKey.isChecked() ? "" : key.getText().toString().trim();
        if (!TranslationSettings.validKey(newKey)) {
            key.setError(getString(R.string.invalid_key));
            key.requestFocus();
            return null;
        }
        return new Draft(saved, endpoint, modelName, newKey, clearKey.isChecked(), primary, other);
    }

    private void draftChanged() {
        request.cancel();
        status.setText("");
        setIdle();
        boolean useDemo = demo.isChecked();
        apiFields.setVisibility(useDemo ? View.GONE : View.VISIBLE);
        demoNote.setVisibility(useDemo ? View.VISIBLE : View.GONE);
        boolean hasMatchingKey = false;
        try {
            hasMatchingKey = saved.hasKey && saved.address.equals(
                    TranslationSettings.normalizeAddress(this, address.getText().toString().trim()));
        } catch (IllegalArgumentException ignored) {
            // An incomplete address cannot reference a stored credential.
        }
        clearKey.setVisibility(hasMatchingKey ? View.VISIBLE : View.GONE);
        if (!hasMatchingKey && clearKey.isChecked()) {
            clearKey.setChecked(false);
        }
        key.setEnabled(!clearKey.isChecked());
        key.setHint(hasMatchingKey ? getText(R.string.key_saved) : null);
        primaryButton.setText(primary.label);
        otherButton.setText(other.label);
    }

    private void setIdle() {
        load.setEnabled(true);
        test.setEnabled(true);
    }

    private void showFailure(UiRequest.Failure failure) {
        setIdle();
        status.setText(failure.message(this));
        Toast.makeText(this, failure.message(this), Toast.LENGTH_LONG).show();
    }

    private Button languageRow(LinearLayout parent, int title, boolean first) {
        LinearLayout row = NativeUi.row(this);
        NativeUi.fill(row, NativeUi.title(this, title, 16));
        Button button = NativeUi.button(this, (first ? primary : other).label, false,
                view -> chooseLanguage(first));
        row.addView(button);
        parent.addView(row);
        return button;
    }

    private void chooseLanguage(boolean first) {
        Language[] options = Language.values();
        String[] names = new String[options.length];
        for (int index = 0; index < options.length; index++) {
            names[index] = getString(options[index].label);
        }
        new AlertDialog.Builder(this).setTitle(first ? R.string.primary_language : R.string.other_language)
                .setSingleChoiceItems(names, (first ? primary : other).ordinal(), (dialog, index) -> {
                    Language choice = options[index];
                    if (first) {
                        if (choice == other) {
                            other = primary;
                        }
                        primary = choice;
                    } else {
                        if (choice == primary) {
                            primary = other;
                        }
                        other = choice;
                    }
                    draftChanged();
                    dialog.dismiss();
                }).setNegativeButton(R.string.cancel, null).show();
    }

    private TextView addNote(LinearLayout parent, int label) {
        TextView note = NativeUi.text(this, 14, true);
        note.setText(label);
        parent.addView(note);
        return note;
    }

    private EditText addInput(LinearLayout parent, int label, int inputVariation) {
        EditText field = new EditText(this);
        field.setId(View.generateViewId());
        field.setSingleLine();
        field.setInputType(InputType.TYPE_CLASS_TEXT | inputVariation);
        field.setSaveEnabled(false);
        addNote(parent, label).setLabelFor(field.getId());
        parent.addView(field);
        return field;
    }

    private record Draft(TranslationSettings previous, String address, String model, String key,
                         boolean clearKey, Language primary, Language other) {}
}
