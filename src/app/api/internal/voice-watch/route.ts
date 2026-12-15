import { after } from 'next/server';
import { handleVoiceWatch } from '@/features/voice/voice-watch-server';
export const maxDuration = 90;
export async function POST(request: Request) {
  return handleVoiceWatch(request, process.env, { defer: work => after(work) });
}
