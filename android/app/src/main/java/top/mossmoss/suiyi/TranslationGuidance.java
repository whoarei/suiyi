package top.mossmoss.suiyi;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class TranslationGuidance {
    record Label(String zh, String en) {
        String local(Context context) {
            Configuration config = context.getResources().getConfiguration();
            String language = (Build.VERSION.SDK_INT >= 24 ? config.getLocales().get(0) : config.locale).getLanguage();
            return "zh".equals(language) ? zh : en;
        }
    }
    record Choice(String id, Label label, Label chip, String prompt) {}
    record Group(String id, Label label, int color, List<Choice> options) {}
    static final int MAX_NOTE = 500;
    static final TranslationGuidance EMPTY = new TranslationGuidance(Collections.emptyMap(), "");
    private static List<Group> catalog;
    final Map<String, String> choices;
    final String note;

    TranslationGuidance(Map<String, String> choices, String note) {
        this.choices = Collections.unmodifiableMap(new LinkedHashMap<>(choices));
        this.note = note.trim();
    }

    static synchronized List<Group> groups(Context context) {
        if (catalog != null) return catalog;
        List<Group> groups = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                context.getAssets().open("translation-options.json"), StandardCharsets.UTF_8))) {
            StringBuilder data = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) data.append(line);
            JSONArray items = new JSONArray(data.toString());
            for (int i = 0; i < items.length(); i++) {
                JSONObject group = items.getJSONObject(i);
                List<Choice> choices = new ArrayList<>();
                JSONArray options = group.getJSONArray("options");
                for (int j = 0; j < options.length(); j++) {
                    JSONObject option = options.getJSONObject(j);
                    Label label = label(option);
                    Label chip = option.has("chip") ? label(option.getJSONObject("chip")) : label;
                    choices.add(new Choice(option.getString("id"), label, chip, option.optString("prompt")));
                }
                groups.add(new Group(group.getString("id"), label(group),
                        android.graphics.Color.parseColor(group.getString("color")), choices));
            }
        } catch (IOException | JSONException error) {
            throw new IllegalStateException("Invalid translation options asset", error);
        }
        catalog = Collections.unmodifiableList(groups);
        return catalog;
    }

    private static Label label(JSONObject item) throws JSONException {
        return new Label(item.getString("zh"), item.getString("en"));
    }

    static TranslationGuidance fromChoices(String json) {
        Map<String, String> values = new LinkedHashMap<>();
        try {
            JSONObject data = new JSONObject(json);
            for (Iterator<String> keys = data.keys(); keys.hasNext();) {
                String key = keys.next();
                values.put(key, data.optString(key));
            }
        } catch (JSONException ignored) {
            return EMPTY;
        }
        return new TranslationGuidance(values, "");
    }

    String encodeChoices() { return new JSONObject(choices).toString(); }

    TranslationGuidance resolve(TranslationGuidance defaults) {
        Map<String, String> values = new LinkedHashMap<>(defaults.choices);
        values.putAll(choices);
        return new TranslationGuidance(values, note);
    }

    String instruction(Context context) {
        StringBuilder text = new StringBuilder();
        for (Group group : groups(context)) {
            for (Choice option : group.options) {
                if (option.id.equals(choices.get(group.id)) && !option.prompt.isEmpty()) {
                    text.append(option.prompt).append(' ');
                }
            }
        }
        if (!note.isEmpty()) {
            text.append("For this translation, the following user note takes precedence over style preferences for wording, terminology and tone. Keep the required translation direction and response structure. Note: ")
                    .append(JSONObject.quote(note)).append(' ');
        }
        return text.toString();
    }

    String format(String source, String translation) throws TranslationClient.TranslationFailure {
        if (!"bilingual".equals(choices.get("output"))) return translation;
        String separator = source.contains("\r\n") ? "\r\n\r\n" : "\n\n";
        String result = source + separator + translation;
        if (result.length() > TranslationClient.MAX_RESULT) {
            throw new TranslationClient.TranslationFailure(R.string.invalid_result);
        }
        return result;
    }

    @Override public boolean equals(Object value) {
        return value instanceof TranslationGuidance other && note.equals(other.note) && choices.equals(other.choices);
    }

    @Override public int hashCode() { return 31 * choices.hashCode() + note.hashCode(); }

    boolean active() { return !note.isEmpty() || !choices.isEmpty(); }
}
