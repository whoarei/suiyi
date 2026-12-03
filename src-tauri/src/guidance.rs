use serde::{Deserialize, Serialize};
use std::{collections::BTreeMap, sync::LazyLock};

pub type Choices = BTreeMap<String, String>;

#[derive(Deserialize, Serialize)]
pub struct Group {
    id: String,
    zh: String,
    en: String,
    color: String,
    options: Vec<Choice>,
}

#[derive(Deserialize, Serialize)]
struct ChipLabel {
    zh: String,
    en: String,
}

#[derive(Deserialize, Serialize)]
struct Choice {
    id: String,
    zh: String,
    en: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    chip: Option<ChipLabel>,
    #[serde(default, skip_serializing)]
    prompt: String,
}

pub static GROUPS: LazyLock<Vec<Group>> = LazyLock::new(|| {
    serde_json::from_str(include_str!("../../shared/translation-options.json"))
        .expect("translation options")
});

#[derive(Clone, Debug, Default, PartialEq, Eq, Deserialize, Serialize)]
#[serde(default)]
pub struct Guidance {
    pub choices: Choices,
    pub note: String,
}

impl Guidance {
    pub fn resolve(mut self, defaults: &Choices) -> Result<Self, String> {
        self.note = self.note.trim().to_owned();
        if crate::store::utf16_len(&self.note) > 500 {
            return Err("补充说明最多可输入 500 个字符。".into());
        }
        let mut choices = defaults.clone();
        choices.append(&mut self.choices);
        validate(&choices)?;
        self.choices = choices;
        Ok(self)
    }

    pub fn instruction(&self) -> String {
        let mut parts = Vec::new();
        for group in GROUPS.iter() {
            if let Some(choice) = self.choices.get(&group.id)
                && let Some(option) = group.options.iter().find(|o| &o.id == choice)
                && !option.prompt.is_empty()
            {
                parts.push(option.prompt.clone());
            }
        }
        if !self.note.is_empty() {
            parts.push(format!("For this translation, the following user note takes precedence over style preferences for wording, terminology and tone. Keep the required translation direction and response structure. Note: {}", serde_json::to_string(&self.note).unwrap()));
        }
        parts.join(" ")
    }

    pub fn format(&self, source: &str, translation: String) -> Result<String, crate::api::Failure> {
        if self.choices.get("output").is_some_and(|o| o == "bilingual") {
            let separator = if source.contains("\r\n") {
                "\r\n\r\n"
            } else {
                "\n\n"
            };
            let result = format!("{source}{separator}{translation}");
            if crate::store::utf16_len(&result) > 8000 {
                return Err("译文过长，请缩短原文。".into());
            }
            Ok(result)
        } else {
            Ok(translation)
        }
    }
}

pub fn validate(choices: &Choices) -> Result<(), String> {
    if choices.iter().all(|(group, value)| {
        GROUPS
            .iter()
            .any(|g| &g.id == group && g.options.iter().any(|o| &o.id == value))
    }) {
        Ok(())
    } else {
        Err("翻译偏好无效，请重新选择。".into())
    }
}

const HISTORY_LIMIT: usize = 20;

pub fn read_history(data: &[u8]) -> Vec<Guidance> {
    let mut history = Vec::new();
    for item in serde_json::from_slice::<Vec<serde_json::Value>>(data).unwrap_or_default() {
        let entry = match item {
            serde_json::Value::String(note) => Guidance {
                note,
                ..Default::default()
            },
            value => match serde_json::from_value(value) {
                Ok(entry) => entry,
                Err(_) => continue,
            },
        };
        if let Ok(entry) = entry.resolve(&Choices::new())
            && (!entry.note.is_empty() || !entry.choices.is_empty())
            && !history.contains(&entry)
        {
            history.push(entry);
            if history.len() == HISTORY_LIMIT {
                break;
            }
        }
    }
    history
}

pub fn recent_notes(history: &[Guidance], entry: Guidance) -> Vec<Guidance> {
    if entry.note.is_empty() && entry.choices.is_empty() {
        return history.to_vec();
    }
    let mut next = vec![entry.clone()];
    next.extend(
        history
            .iter()
            .filter(|existing| **existing != entry)
            .take(HISTORY_LIMIT - 1)
            .cloned(),
    );
    next
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn history_migrates_plain_notes_and_compares_the_entire_combination() {
        let history = read_history(
            br#"["ticket", {"note":"ticket","choices":{"strategy":"literal"}}, null, "ticket"]"#,
        );
        assert_eq!(history.len(), 2);
        assert!(history[0].choices.is_empty());
        let tagged = history[1].clone();
        let tags_only = Guidance {
            note: String::new(),
            choices: tagged.choices.clone(),
        };
        let history = recent_notes(&recent_notes(&history, tags_only), tagged.clone());
        assert_eq!(history.len(), 3);
        assert_eq!(history[0], tagged);
        assert!(history[1].note.is_empty());
        assert_eq!(recent_notes(&history, Guidance::default()), history);
        assert_eq!(
            read_history(&serde_json::to_vec(&history).unwrap()),
            history
        );
    }

    #[test]
    fn history_keeps_the_last_twenty_combinations() {
        let mut history = Vec::new();
        for i in 0..22 {
            history = recent_notes(
                &history,
                Guidance {
                    note: i.to_string(),
                    ..Default::default()
                },
            );
        }
        assert_eq!(history.len(), 20);
        assert_eq!(history.last().unwrap().note, "2");
    }
}
