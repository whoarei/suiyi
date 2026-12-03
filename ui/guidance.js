// Only explicit per-translation choices become tokens and history entries.
export function guidanceEditor(panel, groups, locale, t) {
  const find = id => panel.querySelector('#' + id);
  const palette = find('override-options'), tokens = find('note-tokens'), note = find('note');
  const recent = find('recent-notes'), list = find('note-history');
  const buttons = new Map();
  let choices = {}, history = [];
  const label = item => item[locale === 'en' ? 'en' : 'zh'];
  function chip(group, choice, tag = 'button') {
    const el = document.createElement(tag);
    if (tag === 'button') el.type = 'button';
    el.className = 'guidance-chip';
    el.style.setProperty('--chip-hue', group.color);
    el.textContent = label(choice.chip || choice);
    el.title = label(group) + ' · ' + el.textContent;
    return el;
  }
  for (const group of groups) {
    const options = new Map();
    for (const choice of group.options) {
      const button = chip(group, choice);
      button.setAttribute('aria-label', button.title);
      button.onclick = () => { choices[group.id] = choice.id; renderChoices(); };
      options.set(choice.id, button);
      palette.append(button);
    }
    buttons.set(group.id, options);
  }
  function renderChoices() {
    tokens.replaceChildren();
    for (const group of groups) {
      const selected = choices[group.id];
      for (const [id, button] of buttons.get(group.id)) {
        button.setAttribute('aria-pressed', String(id === selected));
      }
      const choice = group.options.find(option => option.id === selected);
      if (!choice) continue;
      const token = chip(group, choice);
      token.setAttribute('aria-label', t('移除 {tag}', { tag: token.title }));
      token.textContent += ' ×';
      token.onclick = () => {
        delete choices[group.id];
        renderChoices();
        buttons.get(group.id).get(choice.id).focus();
      };
      tokens.append(token);
    }
  }
  function closeHistory() {
    list.hidden = true;
    recent.setAttribute('aria-expanded', 'false');
  }
  function set(entry) {
    choices = { ...entry.choices };
    note.value = entry.note;
    renderChoices();
    closeHistory();
  }
  function renderHistory() {
    list.replaceChildren();
    for (const entry of history) {
      const row = document.createElement('button');
      row.type = 'button';
      row.className = 'history-entry';
      for (const group of groups) {
        const choice = group.options.find(option => option.id === entry.choices[group.id]);
        if (choice) row.append(chip(group, choice, 'span'));
      }
      if (entry.note) {
        const content = document.createElement('span');
        content.className = 'history-note';
        content.textContent = entry.note;
        row.append(content);
      }
      row.onclick = () => { set(entry); note.focus(); };
      list.append(row);
    }
  }
  recent.onclick = () => {
    if (!list.hidden) return closeHistory();
    renderHistory();
    list.hidden = false;
    recent.setAttribute('aria-expanded', 'true');
  };
  panel.addEventListener('keydown', event => {
    if (event.key === 'Escape' && !event.isComposing && !list.hidden) {
      event.stopPropagation(); event.preventDefault(); closeHistory(); recent.focus();
    }
  });
  return {
    set,
    read: () => ({ choices: { ...choices }, note: note.value.trim() }),
    setHistory(entries) {
      history = entries;
      recent.disabled = !history.length;
      if (!list.hidden) renderHistory();
    }
  };
}
