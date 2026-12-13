/**
 * The scope check the backend puts above a lesson, as the one quote that opens the answer
 * ("> Bạn muốn hỏi về “container” trong dự án Java Web phải không? …"). Only a quote that opens
 * the answer is this note; a quote inside the lesson is course content and stays where it is.
 */
const QUOTE_LINE = /^ {0,3}>[ \t]?(.*)$/;
const INLINE_MARKUP = /\*\*|__|`/g;

export function splitScopeNote(markdown) {
  const text = String(markdown ?? '');
  const lines = text.replace(/\r\n?/g, '\n').split('\n');
  let index = 0;
  while (index < lines.length && !lines[index].trim()) index += 1;
  const quoted = [];
  while (index < lines.length) {
    const match = QUOTE_LINE.exec(lines[index]);
    if (!match) break;
    quoted.push(match[1]);
    index += 1;
  }
  const note = quoted.join(' ').replace(INLINE_MARKUP, '').replace(/\s+/g, ' ').trim();
  if (!note) return { note: '', body: text };
  return { note, body: lines.slice(index).join('\n').replace(/^(?:[ \t]*\n)+/, '') };
}
