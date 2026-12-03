// Keep paragraph breaks outside requests when splitting long OCR results.
// A single long line can still exceed the provider's UTF-16 input limit.
export async function translateScreenshot(text, translate, isCurrent) {
  const limit = 2000;
  const parts = [];
  while (text.length > limit) {
    let end = text.lastIndexOf('\n', limit);
    if (end < 1) end = text.lastIndexOf(' ', limit);
    if (end < 1) {
      end = limit;
      if (text.charCodeAt(end) >= 0xdc00 && text.charCodeAt(end) <= 0xdfff) end--;
    }
    const part = text.slice(0, end);
    const separator = text.slice(end).match(/^\s*/u)[0];
    parts.push({ text: part, separator });
    text = text.slice(end + separator.length);
  }
  parts.push({ text, separator: '' });
  const total = parts.filter(part => part.text.trim()).length;
  let current = 0, output = '';
  for (const part of parts) {
    output += part.text.trim() ? await translate(part.text, ++current, total) : part.text;
    if (!isCurrent()) return '';
    output += part.separator;
  }
  return output;
}
