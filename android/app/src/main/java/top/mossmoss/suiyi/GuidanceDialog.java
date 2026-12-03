package top.mossmoss.suiyi;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputFilter;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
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
            String inherited = group.options().get(0).label().local(activity);
            if (temporary) labels.add("");
            for (TranslationGuidance.Choice option : group.options()) {
                String name = option.label().local(activity);
                if (option.id().equals(current.choices.get(group.id()))) selected = labels.size();
                if (option.id().equals(settings.defaults.choices.get(group.id()))) inherited = name;
                labels.add(name);
            }
            if (temporary) labels.set(0, activity.getString(R.string.use_default, inherited));
            ArrayAdapter<String> adapter = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_item, labels);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinner.setAdapter(adapter);
            spinner.setSelection(selected);
            fields.addView(spinner);
            inputs.put(group, spinner);
        }
        EditText note = NativeUi.editor(activity, R.string.note_example, 2);
        if (temporary) {
            TextView label = NativeUi.title(activity, R.string.translation_note, 14);
            label.setLabelFor(note.getId());
            fields.addView(label);
            note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(TranslationGuidance.MAX_NOTE)});
            note.setText(current.note);
            fields.addView(note);
            List<String> history = settings.recentNotes();
            if (!history.isEmpty()) {
                Button recent = NativeUi.button(activity, R.string.recent_notes, false, view ->
                        new AlertDialog.Builder(activity).setTitle(R.string.recent_notes)
                                .setItems(history.toArray(new String[0]), (dialog, which) -> {
                                    note.setText(history.get(which));
                                    note.setSelection(note.length());
                                }).show());
                fields.addView(recent);
            }
        }
        new AlertDialog.Builder(activity)
                .setTitle(temporary ? R.string.this_translation : R.string.default_options)
                .setView(scroll)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.apply_options, (dialog, which) -> {
                    Map<String, String> choices = new LinkedHashMap<>();
                    for (Map.Entry<TranslationGuidance.Group, Spinner> entry : inputs.entrySet()) {
                        int index = entry.getValue().getSelectedItemPosition() - (temporary ? 1 : 0);
                        TranslationGuidance.Group group = entry.getKey();
                        if (index >= 0) choices.put(group.id(), group.options().get(index).id());
                    }
                    TranslationGuidance next = new TranslationGuidance(choices, temporary ? note.getText().toString() : "");
                    if (temporary) settings.rememberNote(next.note);
                    apply.accept(next);
                }).show();
    }
}
