package top.mossmoss.suiyi;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.ColorUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class GuidanceChips {
    private final Activity activity;
    private final List<TranslationGuidance.Group> groups;
    private final Map<String, String> choices = new LinkedHashMap<>();
    private final Map<TranslationGuidance.Choice, Button> options = new LinkedHashMap<>();
    private final ChipFlow tokens;
    private final EditText note;

    GuidanceChips(LinearLayout fields, Activity activity, TranslationSettings settings, TranslationGuidance current) {
        this.activity = activity;
        groups = TranslationGuidance.groups(activity);
        ChipFlow palette = new ChipFlow(activity);
        fields.addView(palette);
        for (TranslationGuidance.Group group : groups) {
            for (TranslationGuidance.Choice option : group.options()) {
                Button button = chip(group, option, false);
                button.setOnClickListener(view -> {
                    choices.put(group.id(), option.id());
                    renderChoices();
                });
                options.put(option, button);
                palette.addChip(button);
            }
        }

        note = NativeUi.editor(activity, R.string.note_example, 2);
        note.setTextSize(16);
        note.setFilters(new InputFilter[]{new InputFilter.LengthFilter(TranslationGuidance.MAX_NOTE)});
        TextView label = NativeUi.text(activity, 14, true);
        label.setText(R.string.translation_note);
        label.setLabelFor(note.getId());
        fields.addView(label);
        LinearLayout editor = NativeUi.column(activity);
        editor.setBackground(NativeUi.shape(activity, R.color.surface, true));
        int inset = NativeUi.dp(activity, 9);
        editor.setPadding(inset, 0, inset, 0);
        tokens = new ChipFlow(activity);
        editor.addView(tokens);
        editor.addView(note);
        fields.addView(editor);
        List<TranslationGuidance> history = settings.recentNotes();
        Button recent = NativeUi.button(activity, R.string.recent_notes, false, view -> {
            CharSequence[] entries = new CharSequence[history.size()];
            for (int i = 0; i < entries.length; i++) entries[i] = historyLabel(history.get(i));
            new AlertDialog.Builder(activity).setTitle(R.string.recent_notes)
                    .setItems(entries, (dialog, which) -> restore(history.get(which))).show();
        });
        recent.setEnabled(!history.isEmpty());
        fields.addView(recent, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        restore(current);
    }

    TranslationGuidance read() { return new TranslationGuidance(choices, note.getText().toString()); }

    private void restore(TranslationGuidance entry) {
        choices.clear();
        choices.putAll(entry.choices);
        note.setText(entry.note);
        note.setSelection(note.length());
        renderChoices();
    }

    private void renderChoices() {
        tokens.removeAllViews();
        for (TranslationGuidance.Group group : groups) {
            for (TranslationGuidance.Choice option : group.options()) {
                boolean selected = option.id().equals(choices.get(group.id()));
                Button button = options.get(option);
                button.setSelected(selected);
                String text = option.chip().local(activity);
                button.setText(selected ? activity.getString(R.string.selected_tag, text) : text);
                if (selected) {
                    Button remove = chip(group, option, true);
                    remove.setOnClickListener(view -> {
                        choices.remove(group.id());
                        renderChoices();
                        if (!button.isInTouchMode()) button.requestFocus();
                    });
                    tokens.addChip(remove);
                }
            }
        }
        tokens.setVisibility(choices.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private Button chip(TranslationGuidance.Group group, TranslationGuidance.Choice option, boolean removable) {
        Button button = new Button(activity);
        String text = option.chip().local(activity);
        String description = group.label().local(activity) + " · " + text;
        button.setContentDescription(removable ? activity.getString(R.string.remove_tag, description) : description);
        button.setText(removable ? activity.getString(R.string.removable_tag, text) : text);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(NativeUi.dp(activity, 48));
        button.setMinimumHeight(NativeUi.dp(activity, 48));
        int pad = NativeUi.dp(activity, 9);
        button.setPadding(pad, 0, pad, 0);
        button.setStateListAnimator(null);
        button.setTextColor(ink(group));
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(NativeUi.dp(activity, 8));
        shape.setColor(ColorUtils.blendARGB(activity.getColor(R.color.surface), group.color(), 0.15f));
        shape.setStroke(NativeUi.dp(activity, 1), new ColorStateList(
                new int[][]{{android.R.attr.state_selected}, {android.R.attr.state_focused}, {}},
                new int[]{ink(group), ink(group), android.graphics.Color.TRANSPARENT}));
        int vertical = NativeUi.dp(activity, 5);
        button.setBackground(new InsetDrawable(new RippleDrawable(
                ColorStateList.valueOf(activity.getColor(R.color.ripple)), shape, null), 0, vertical, 0, vertical));
        return button;
    }

    private int ink(TranslationGuidance.Group group) {
        return ColorUtils.blendARGB(activity.getColor(R.color.foreground), group.color(), 0.58f);
    }

    private CharSequence historyLabel(TranslationGuidance entry) {
        SpannableStringBuilder label = new SpannableStringBuilder();
        for (TranslationGuidance.Group group : groups) {
            for (TranslationGuidance.Choice option : group.options()) {
                if (!option.id().equals(entry.choices.get(group.id()))) continue;
                if (label.length() > 0) label.append("   ");
                int start = label.length();
                label.append(option.chip().local(activity));
                label.setSpan(new ForegroundColorSpan(ink(group)), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        if (label.length() > 0 && !entry.note.isEmpty()) label.append('\n');
        return label.append(entry.note);
    }

    private static final class ChipFlow extends ViewGroup {
        private final int gap;

        ChipFlow(Context context) {
            super(context);
            gap = NativeUi.dp(context, 4);
        }

        void addChip(Button button) {
            addView(button, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            for (int i = 0; i < getChildCount(); i++) measureChild(getChildAt(i), widthSpec, heightSpec);
            setMeasuredDimension(width, resolveSize(arrange(width, false), heightSpec));
        }

        @Override protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            arrange(right - left, true);
        }

        private int arrange(int width, boolean layout) {
            int x = 0, y = 0, rowHeight = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int w = child.getMeasuredWidth(), h = child.getMeasuredHeight();
                if (x > 0 && x + w > width) {
                    y += rowHeight;
                    x = rowHeight = 0;
                }
                if (layout) {
                    int left = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? width - x - w : x;
                    child.layout(left, y, left + w, y + h);
                }
                x += w + gap;
                rowHeight = Math.max(rowHeight, h);
            }
            return y + rowHeight;
        }
    }
}
