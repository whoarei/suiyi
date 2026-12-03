// Keep paragraph breaks outside requests when splitting long OCR results.
// A single long line can still exceed the provider's UTF-16 input limit.
export async function translateScreenshot(text, translate, isCurrent) {
  const limit = 2000;
  let output = '';
  while (text.length > limit) {
    let end = text.lastIndexOf('\n', limit);
    if (end < 1) end = text.lastIndexOf(' ', limit);
    if (end < 1) {
      end = limit;
      if (text.charCodeAt(end) >= 0xdc00 && text.charCodeAt(end) <= 0xdfff) end--;
    }
    const part = text.slice(0, end);
    output += part.trim() ? await translate(part) : part;
    if (!isCurrent()) return '';
    const separator = text.slice(end).match(/^\s*/u)[0];
    output += separator;
    text = text.slice(end + separator.length);
  }
  return output + (text.trim() ? await translate(text) : text);
}
