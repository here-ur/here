// A saved transcript may end mid-tag. A sentence that mentions the tag is speech.
const annotation = /^[[（(【〈<]([^\]）)】〉>[(（【〈<\n]{1,64}?)[)）\]】〉>]?[.!]?$/u;
const sounds = new Set([
  'lip smack', 'lip smacks', 'lip smacking', 'lips smacking', 'mouth noise', 'click', 'clicking',
  'breath', 'breathing', 'inhale', 'exhale', 'sigh', 'sighs', 'cough', 'coughing', 'coughs',
  'throat clearing', 'clears throat', 'sniff', 'sniffing', 'sneeze', 'silence', 'pause',
  'background noise', 'background speech', 'noise', 'static', 'wind', 'rustling', 'typing',
  'keyboard', 'keyboard typing', 'inaudible', 'unintelligible', 'music', 'no speech',
  '입술 소리', '입맛 다시는 소리', '숨소리', '기침', '한숨', '침묵', '정적', '무음', '잡음', '소음', '배경 소음',
]);

export function isSoundAnnotation(text: string): boolean {
  const tag = annotation.exec(text.trim());
  return !!tag && sounds.has(tag[1].toLowerCase().replace(/[\s_-]+/g, ' ').trim());
}
