export function isGreeting(text: string) {
  return /^(?:ㅎ\s*ㅇ|안녕(?:하세요|하세용|하십니까)?|안뇽|하이|헬로|hi|hello|hey)[\s!?.~ㅋㅎㅠㅜ👋🙂😊]*$/iu.test(text.trim());
}

export function isCasualOpening(text: string) {
  return isGreeting(text) || /^(?:(?:야|너|넌|지금|오늘|Here|히어|근데)\s*)*(?:뭐|모|머)\s*(?:해|해요|하냐|하니|하고\s*있(?:어|어요|니|냐)|하는\s*중(?:이야)?)[\s!?.~ㅋㅎㅠㅜ]*$/iu.test(text.trim());
}
