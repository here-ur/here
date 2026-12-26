// Reads only versioned, static instructions. Never start a session or load env files.
import { createHash } from 'node:crypto';
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { portablePrompt } from '../src/features/chat/prompt-source.ts';

const dir = new URL('../prompts/exports/', import.meta.url);
const file = new URL('here.txt', dir);
const content = portablePrompt();
const digest = createHash('sha256').update(content).digest('hex').slice(0, 12);
const current = existsSync(file) && readFileSync(file, 'utf8') === content;
if (!current && process.argv.includes('--check')) {
  console.error('공유용 파일이 원본과 달라요. npm run prompts:export로 갱신하세요.');
  process.exitCode = 1;
} else {
  if (!current) {
    mkdirSync(dir, { recursive: true });
    const temp = new URL('here.' + process.pid + '.tmp', dir);
    writeFileSync(temp, content, 'utf8');
    renameSync(temp, file);
  }
  console.log('prompts/exports/here.txt', digest, current ? '최신 상태' : '갱신 완료');
}
