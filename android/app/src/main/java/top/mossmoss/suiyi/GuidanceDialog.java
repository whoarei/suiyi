package top.mossmoss.suiyi;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class GuidanceDialog {
    interface Apply { void accept(TranslationGuidance guidance); }

    static void show(Activity activity, TranslationSettings settings, TranslationGuidance current,
                     boolean temporary, Apply apply) {
        LinearLayout fields = NativeUi.column(activity);
        int padding = NativeUi.dp(activity, 20);
        fields.setPadding(padding, 0, padding, 0);
        fields.setFocusableInTouchMode(true);
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(fields);
        if (temporary) {
            GuidanceChips editor = new GuidanceChips(fields, activity, settings, current);
            new AlertDialog.Builder(activity).setTitle(R.string.this_translation).setView(scroll)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.apply_options, (dialog, which) -> {
                        TranslationGuidance next = editor.read();
                        settings.rememberNote(next);
                        apply.accept(next);
                    }).show();
            return;
        }
        Map<TranslationGuidance.Group, Spinner> inputs = new LinkedHashMap<>();
        for (TranslationGuidance.Group group : TranslationGuidance.groups(activity)) {
            String title = group.label().local(activity);
            TextView label = NativeUi.text(activity, 14, true);
            label.setText(title);
            fields.addView(label);
            Spinner spinner = new Spinner(activity);
            spinner.setId(View.generateViewId());
            label.setLabelFor(spinner.getId());
            List<String> labels = new ArrayList<>();
            int selected = 0;
            for (TranslationGuidance.Choice option : group.options()) {
                String name = option.label().local(activity);
                if (option.id().equals(current.choices.get(group.id()))) selected = labels.size();
                labels.add(name);
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinner.setAdapter(adapter);
            spinner.setSelection(selected);
            fields.addView(spinner);
            inputs.put(group, spinner);
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.default_options)
                .setView(scroll)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.apply_options, (dialog, which) -> {
                    Map<String, String> choices = new LinkedHashMap<>();
                    for (Map.Entry<TranslationGuidance.Group, Spinner> entry : inputs.entrySet()) {
                        int index = entry.getValue().getSelectedItemPosition();
                        TranslationGuidance.Group group = entry.getKey();
                        if (index >= 0) choices.put(group.id(), group.options().get(index).id());
                    }
                    apply.accept(new TranslationGuidance(choices, ""));
                }).show();
    }
}
