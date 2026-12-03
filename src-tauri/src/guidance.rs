use serde::{Deserialize, Serialize};
use std::{collections::BTreeMap, sync::LazyLock};

pub type Choices = BTreeMap<String, String>;

#[derive(Deserialize, Serialize)]
pub struct Group {
    id: String,
    zh: String,
    en: String,
    options: Vec<Choice>,
}

#[derive(Deserialize, Serialize)]
struct Choice {
    id: String,
    zh: String,
    en: String,
    #[serde(default, skip_serializing)]
    prompt: String,
}

pub static GROUPS: LazyLock<Vec<Group>> = LazyLock::new(|| {
    serde_json::from_str(include_str!("../../shared/translation-options.json"))
        .expect("translation options")
});

#[derive(Clone, Default, Deserialize, Serialize)]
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

pub fn recent_notes(history: &[String], note: &str) -> Vec<String> {
    std::iter::once(note.to_string())
        .chain(history.iter().filter(|n| n.as_str() != note).cloned())
        .take(20)
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reusing_a_note_moves_it_to_the_front_without_duplicates() {
        let mut history = Vec::new();
        for i in 0..22 {
            history = recent_notes(&history, &i.to_string());
        }
        history = recent_notes(&history, "5");
        assert_eq!(history.len(), 20);
        assert_eq!(&history[..2], ["5", "21"]);
        assert_eq!(history.iter().filter(|n| *n == "5").count(), 1);
        assert!(!history.contains(&"1".to_string()));
    }
}
