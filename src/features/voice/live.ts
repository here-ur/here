import { apiUrl } from "../../lib/api-url.ts";
import type { PendingPreferenceTurn } from './live-preference-turns.ts';
import type { Handlers, Realtime } from "./realtime.ts";
import type { StyleId } from "../../lib/onboarding.ts";
import { createOutputAudioMeter } from "./output-audio-meter.ts";
import { createInputAudioMeter } from "../cat/input-audio-meter.ts";
import { microphoneErrorMessage } from "./microphone-permission.ts";
import { liveConversation, type LiveDelegateReply } from "./live-conversation.ts";
import { requestVoiceMemory, VoiceMemoryAccessError } from "./voice-memory-client.ts";
import { liveContextChunks } from "./live-context.ts";
import { voiceTiming } from "./voice-timing.ts";
import { livePlaybackGate } from './live-playback-gate.ts';
import { voiceConnectionErrorMessage } from './voice-errors.ts';

const CONNECTION_ERROR = "음성 대화를 연결하지 못했어요. 잠시 후 다시 눌러 주세요.";
export class LiveConnectionError extends Error {
  readonly status: number;
  constructor(status: number, code?: unknown) { super(voiceConnectionErrorMessage(status, code)); this.status = status; }
  static async fromResponse(response: Response) {
    const body = await response.json().catch(() => null);
    return new LiveConnectionError(response.status, body?.code);
  }
}
export async function connectLive(
  h: Handlers,
  persona: { name?: string; voice?: string; nickname?: string; style?: StyleId } = {},
  signal?: AbortSignal,
  accessToken?: string,
  options: { microphone?: boolean; startedAt?: number;
    historyManaged?: boolean; pendingPreferenceTurns?: (latestText: string) => PendingPreferenceTurn[];
    inputStream?: MediaStream; onDiagnostic?: (event: string) => void } = {},
): Promise<Realtime> {
  const controller = new AbortController();
  const timing = voiceTiming(undefined, undefined, options.startedAt);
  timing('connect_begin');
  const peer = new RTCPeerConnection();
  // Pre-negotiate the event channel to avoid an extra data-channel handshake.
  const channel = peer.createDataChannel("live-events", { negotiated: true, id: 4 });
  timing('peer_ready');
  const audio = new Audio();
  audio.autoplay = false;
  audio.muted = false;
  let mic: MediaStream | undefined;
  let microphoneError: string | undefined;
  const callId = crypto.randomUUID();
  let sessionRequested = false;
  let deadlineTimer: ReturnType<typeof setTimeout> | undefined;
  let started = false, closed = false, closing = false, memory = false;
  let requestedMic = options.microphone !== false;
  let requestedSound = true, contextMuted = false;
  const acknowledgments = new Map<string, { resolve(): void; reject(error: Error): void }>();
  let status: Parameters<Handlers["onStatus"]>[0] = "connecting";
  let lastSpeechAt = 0;
  let closeTimer: ReturnType<typeof setTimeout> | undefined;
  let startTimer: ReturnType<typeof setTimeout> | undefined;
  let resumePlayback: (() => void) | undefined;
  let silenceContext: AudioContext | undefined;
  let silenceSource: ConstantSourceNode | undefined;
  let readyResolve!: () => void, readyReject!: (error: Error) => void;
  const ready = new Promise<void>((resolve, reject) => { readyResolve = resolve; readyReject = reject; });
  // Setup can fail before awaiting readiness. Attach a handler immediately.
  void ready.catch(() => {});
  const updateStatus = (next: typeof status) => {
    if (status === next || closed || closing) return;
    status = next; h.onStatus(next);
  };
  function send(event: object) {
    if (!started || closed || closing || channel.readyState !== "open") return;
    const command = event as { type: string; content?: string };
    const contents = typeof command.content === "string" ? (command.content ? liveContextChunks(command.content) : ['']) : [undefined];
    for (const content of contents) channel.send(JSON.stringify({ ...event, ...(content !== undefined ? { content } : {}), event_id: crypto.randomUUID() }));
  }
  async function appendContext(context: unknown, signal: AbortSignal) {
    const chunks = liveContextChunks(JSON.stringify({ backend_context: context }));
    // Every chunk must be accepted. Register all callbacks before sending anything.
    await Promise.all(chunks.map(content => new Promise<void>((resolve, reject) => {
      const id = crypto.randomUUID();
      const finish = (error?: Error) => { acknowledgments.delete(id); signal.removeEventListener('abort', abort); if (error) reject(error); else resolve(); };
      const abort = () => finish(Error('context_cancelled'));
      if (signal.aborted || !started || closed || closing || channel.readyState !== 'open') { reject(Error('context_unavailable')); return; }
      acknowledgments.set(id, { resolve: () => finish(), reject: finish });
      signal.addEventListener('abort', abort, { once: true });
      try { channel.send(JSON.stringify({ type: 'session.thinking.append', delegation_id: null, content, event_id: id })); }
      catch { finish(Error('context_unavailable')); }
    })));
  }
  const playback = livePlaybackGate({
    mute: blocked => { contextMuted = blocked; audio.muted = contextMuted || !requestedSound; },
    instruction: content => send({ type: 'session.instructions.append', delegation_id: null, content }),
    append: appendContext,
  });
  function pendingPreferences(latestText?: string) {
    const turns = memory && accessToken && latestText ? options.pendingPreferenceTurns?.(latestText) : undefined;
    return turns?.length ? {pendingPreferenceTurns: turns} : {};
  }
  const conversation = liveConversation({
    contextEnabled: () => memory && Boolean(accessToken),
    contextPending: () => { if (memory && accessToken) playback.begin(); },
    applyContext: (context, signal) => playback.apply(context, signal),
    contextFailed: () => fail('사용자 맥락을 불러오지 못했어요. 마이크를 눌러 다시 연결해 주세요.'),
    prepareContext: async (messages, workSignal) => {
      if (!memory || !accessToken) return {};
      const response = await fetch(apiUrl('/api/live/context'), {
        method: 'POST', credentials: 'same-origin', cache: 'no-store',
        headers: { 'Content-Type': 'application/json', ...(callId ? { 'x-here-voice-call': callId } : {}), Authorization: `Bearer ${accessToken}` },
        body: JSON.stringify({ messages, ...pendingPreferences(messages.at(-1)?.content) }), signal: AbortSignal.any([workSignal, controller.signal, AbortSignal.timeout(8000)]),
      });
      if (response.status === 401 || response.status === 403) fail('회원·이용 동의를 다시 확인하려면 새로고침해 주세요.');
      if (!response.ok) throw Error('context_unavailable');
      const { context } = await response.json();
      if (!context || typeof context.tone_guidance !== 'string' || typeof context.chat_summary !== 'string' || !Array.isArray(context.retrieved_memories)) throw Error('invalid_context');
      return context;
    },
    partial: (role, text) => {
      if (closing || closed) return;
      if (role === "user") h.onUserPartial(text);
      else h.onAssistantPartial(text);
    },
    complete: (role, text) => {
      if (role === "user") h.onUserText(text); else h.onAssistantText(text);
    },
    remember: (text, sourceId) => {
      if (options.historyManaged || !memory || !accessToken || options.microphone === false) return;
      // Keepalive, no call-abort signal: closing voice must not cancel the last save.
      void requestVoiceMemory({ action: "remember", text, sourceId }, accessToken).then(() => {
        options.onDiagnostic?.("memory.accepted");
      }).catch(error => {
        options.onDiagnostic?.("memory.failed");
        if (closed || closing) return;
        if (error instanceof VoiceMemoryAccessError) fail("회원·이용 동의를 다시 확인하려면 새로고침해 주세요.");
        else h.onMemoryWarning?.("이번 발언의 기억 저장을 요청하지 못했어요. 음성 대화는 계속할 수 있어요.");
      });
    },
    delegate: async (messages, workSignal) => {
      const response = await fetch(apiUrl("/api/live/delegate"), {
        method: "POST", credentials: "same-origin", cache: "no-store",
        headers: { "Content-Type": "application/json", ...(callId ? { "x-here-voice-call": callId } : {}), ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}) },
        body: JSON.stringify({ messages, ...pendingPreferences(messages.at(-1)?.content), name: persona.name, nickname: persona.nickname, style: persona.style }),
        signal: AbortSignal.any([workSignal, controller.signal, AbortSignal.timeout(110_000)]),
      });
      if (response.status === 401 || response.status === 403) fail("회원·이용 동의를 다시 확인하려면 새로고침해 주세요.");
      if (!response.ok) throw new Error("delegation_failed");
      const reply = await response.json() as LiveDelegateReply;
      if (typeof reply.reply !== "string" || !reply.reply.trim() || reply.reply.length > 12_000) throw new Error("invalid_delegation");
      options.onDiagnostic?.(`delegation.completed:sources=${reply.sources?.length ?? 0}`);
      return reply;
    },
    result: reply => {
      if (reply.crisis) h.onTool("show_crisis_help");
      if (reply.suggest) h.onTool("show_get_help");
      h.onSearchSources?.(Array.isArray(reply.sources) ? reply.sources : []);
    }, send,
  }, crypto.randomUUID());

  // Live has no output-audio-done event. Drive both lip sync and speaking state
  // from actual playback energy; a transcript acknowledgment is not playback.
  const meter = createOutputAudioMeter((level, shape) => {
    if (closed || closing) return;
    h.onOutputLevel?.(level, shape);
    if (level > .035) {
      lastSpeechAt = performance.now();
      timing("first_audio"); updateStatus("speaking");
    }
  }, speech => {
    playback.observe(speech);
  }, true);
  meter.setEnabled(true);
  // 내 말소리에 반응하는 이퀄라이저용. 받는 쪽이 있을 때만 만들고, 실패해도 음성 연결에는 영향을 주지 않는다.
  const inputMeter = h.onInputLevels ? createInputAudioMeter(bands => { if (!closed && !closing) h.onInputLevels?.(bands); }) : undefined;
  const monitor = setInterval(() => {
    if (closed || closing || !started) return;
    if (status === "speaking" && performance.now() - lastSpeechAt > 1400) {
      updateStatus(requestedMic && mic ? "listening" : "idle");
    }
  }, 150);

  let mediaStopped = false;
  function stopMedia() {
    if (mediaStopped) return;
    mediaStopped = true;
    inputMeter?.close();
    mic?.getTracks().forEach(track => { track.enabled = false; track.stop(); });
    silenceSource?.stop();
    if (silenceContext) void silenceContext.close().catch(() => {});
    audio.muted = true;
    audio.pause();
  }
  function cleanup() {
    if (closed) return;
    conversation.close();
    playback.close();
    closed = true;
    controller.abort();
    for (const pending of acknowledgments.values()) pending.reject(Error('session_closed'));
    acknowledgments.clear();
    clearInterval(monitor); clearTimeout(deadlineTimer); clearTimeout(closeTimer); clearTimeout(startTimer);
    signal?.removeEventListener("abort", close);
    if (resumePlayback) {
      document.removeEventListener("pointerdown", resumePlayback);
      document.removeEventListener("keydown", resumePlayback);
    }
    meter.close();
    channel.onmessage = channel.onerror = channel.onclose = null;
    peer.ontrack = peer.onconnectionstatechange = null;
    stopMedia();
    audio.srcObject = null;
    channel.close(); peer.close();
    readyReject(new Error(CONNECTION_ERROR));
  }
  function close() {
    if (closed || closing) return;
    if (sessionRequested && accessToken) void fetch(apiUrl('/api/live/close'), {
      method: 'POST', keepalive: true, headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${accessToken}` },
      body: JSON.stringify({ callId }),
    }).catch(() => {});
    conversation.stopWork();
    playback.close();
    // Release the device immediately, but keep events open for the final
    // transcript and provider acknowledgement. Never reopen after ending.
    stopMedia();
    if (started && channel.readyState === "open") {
      closing = true;
      closeTimer = setTimeout(cleanup, 15_000);
      try {
        channel.send(JSON.stringify({ type: "session.close", event_id: crypto.randomUUID() }));
      } catch { cleanup(); }
    } else cleanup();
  }

  function fail(message: string) {
    if (closed || closing) return;
    h.onStatus("idle"); h.onError(message);
    readyReject(new Error(message)); close();
  }
  function applyMic() {
    mic?.getTracks().forEach(track => { track.enabled = started && requestedMic && !closed && !closing; });
    if (started) send({ type: requestedMic ? "session.input_audio.unmute" : "session.input_audio.mute" });
  }
  signal?.addEventListener("abort", close, { once: true });
  channel.onmessage = message => {
    if (closed) return;
    let event: Record<string, unknown>;
    try { event = JSON.parse(message.data); } catch { return; }
    if (!event || typeof event !== "object") return;
    if (event.type === 'session.thinking.appended' && typeof event.client_event_id === 'string') acknowledgments.get(event.client_event_id)?.resolve();
    if (event.type === "session.delegation.created" || event.type === "session.started" || event.type === "session.closed") options.onDiagnostic?.(event.type);
    if (event.type === "session.started" && !started) {
      started = true; clearTimeout(startTimer); timing("channel_ready");
      applyMic(); updateStatus(mic && requestedMic ? "listening" : "idle");
      readyResolve();
    } else if (event.type === "session.closed") {
      if (!closing) { h.onStatus("idle"); h.onError("음성 대화가 종료됐어요. 마이크를 눌러 다시 이어갈 수 있어요."); }
      cleanup();
    } else if (event.type === "error") {
      fail("음성 요청을 처리하지 못했어요. 마이크를 다시 눌러 주세요.");
    }
    else if (event.type === 'session.output_transcript.delta' && contextMuted) return;
    else conversation.accept(event);
  };
  channel.onerror = () => fail(CONNECTION_ERROR);
  channel.onclose = () => { if (!closed) { if (!closing) fail(CONNECTION_ERROR); cleanup(); } };
  peer.onconnectionstatechange = () => { if (peer.connectionState === "failed") { fail(CONNECTION_ERROR); cleanup(); } };
  peer.ontrack = event => {
    if (closed || closing) return;
    const stream = event.streams[0] ?? new MediaStream([event.track]);
    audio.srcObject = stream; meter.attach(stream, audio);
    const play = () => {
      if (closed || closing) return;
      void audio.play().then(() => {
        if (closed || closing) return;
        document.removeEventListener("pointerdown", play); document.removeEventListener("keydown", play);
        resumePlayback = undefined;
      }).catch(error => {
        if (closed || closing) return;
        if (error instanceof DOMException && error.name === "NotAllowedError") {
          if (!resumePlayback) {
            resumePlayback = play;
            document.addEventListener("pointerdown", play); document.addEventListener("keydown", play);
          }
        } else fail("소리를 재생할 수 없어요. 마이크를 다시 눌러 주세요.");
      });
    };
    play();
  };
  try {
    if (signal?.aborted) throw new DOMException("Aborted", "AbortError");
    h.onStatus("connecting");
    let sender: RTCRtpSender | undefined;
    let parallelMedia = false;
    // Only overlap an already-authorized device open with signaling. A pending
    // permission prompt must not create a paid session before permission resolves.
    if (options.microphone !== false && !options.inputStream && navigator.permissions?.query) {
      try {
        const permission = await navigator.permissions?.query({ name: 'microphone' as PermissionName });
        controller.signal.throwIfAborted();
        if (permission?.state === 'granted') {
          parallelMedia = true;
          sender ??= peer.addTransceiver('audio', { direction: 'sendrecv' }).sender;
        }
      } catch { controller.signal.throwIfAborted(); }
    }
    timing('permission_ready');
    const prepareMedia = async () => {
      if (options.microphone !== false) {
        try {
          mic = options.inputStream ?? await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true } });
          if (closed || closing) { mic.getTracks().forEach(t => t.stop()); throw new DOMException("Aborted", "AbortError"); }
          mic.getTracks().forEach(track => { track.enabled = false; });
          if (sender) await sender.replaceTrack(mic.getAudioTracks()[0]);
          else mic.getTracks().forEach(track => peer.addTrack(track, mic!));
          inputMeter?.attach(mic);
        } catch (error) {
          if (closed || closing) throw error;
          microphoneError = microphoneErrorMessage(error);
          mic?.getTracks().forEach(track => track.stop()); mic = undefined;
          if (!sender) peer.addTransceiver("audio", { direction: "recvonly" });
        }
      } else {
        // A receive-only session still needs an advancing input timeline.
        // A generated silent track is not microphone access or recorded user audio.
        silenceContext = new AudioContext();
        const destination = silenceContext.createMediaStreamDestination();
        silenceSource = silenceContext.createConstantSource();
        silenceSource.offset.value = 0; silenceSource.connect(destination); silenceSource.start();
        if (sender) await sender.replaceTrack(destination.stream.getAudioTracks()[0]);
        else peer.addTrack(destination.stream.getAudioTracks()[0], destination.stream);
        void silenceContext.resume().catch(() => {});
      }
      controller.signal.throwIfAborted(); timing("media_ready");
    };
    const mediaReady = prepareMedia();
    void mediaReady.catch(() => {});
    if (!parallelMedia) await mediaReady;
    await peer.setLocalDescription(await peer.createOffer());
    timing('offer_ready');
    // The server answer contains reachable ICE candidates. Gathering continues in
    // the browser while the authenticated session request is in flight.
    controller.signal.throwIfAborted(); timing('session_request');
    sessionRequested = true;
    const exchange = fetch(apiUrl("/api/live"), {
      method: "POST", credentials: "same-origin", cache: "no-store",
      headers: { "Content-Type": "application/json", ...(callId ? { "x-here-voice-call": callId } : {}), ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}) },
      body: JSON.stringify({ sdp: peer.localDescription?.sdp, dcid: 4, callId, meteringVersion: 2 }),
      signal: AbortSignal.any([controller.signal, AbortSignal.timeout(25_000)]),
    });
    // Starting Web Audio can block the main thread on the first call. Do that
    // while the session request is already in flight, before remote audio arrives.
    meter.initialize(); timing('player_ready');
    const response = await exchange;
    if (!response.ok) throw await LiveConnectionError.fromResponse(response);
    const result = await response.json();
    if (typeof result.sdp !== "string" || !result.sdp.startsWith("v=0")) throw new Error(CONNECTION_ERROR);
    if (typeof result.callId !== 'string' || !Number.isFinite(result.deadlineAt)) throw new Error(CONNECTION_ERROR);
    if (result.callId !== callId) throw new Error(CONNECTION_ERROR);
    deadlineTimer = setTimeout(() => { h.onStatus('idle'); h.onError('음성 대화 이용 시간이 끝났어요. 글 대화로 이어갈 수 있어요.'); close(); }, Math.max(0, result.deadlineAt * 1000 - Date.now()));
    memory = result.memory === true && Boolean(accessToken);
    controller.signal.throwIfAborted(); timing("session_key");
    await mediaReady;
    controller.signal.throwIfAborted();
    startTimer = setTimeout(() => fail(CONNECTION_ERROR), 20_000);
    await peer.setRemoteDescription({ type: "answer", sdp: result.sdp });
    await ready;
    if (result.awaitingStart === true) {
      const statusSignal = AbortSignal.any([controller.signal, AbortSignal.timeout(8000)]);
      while (true) {
        statusSignal.throwIfAborted();
        const observedAt = performance.now();
        const statusResponse = await fetch(apiUrl(`/api/live/status?callId=${encodeURIComponent(callId)}`), {
          headers: { Authorization: `Bearer ${accessToken}` }, cache: 'no-store', signal: statusSignal,
        });
        if (!statusResponse.ok) throw new Error(CONNECTION_ERROR);
        const state = await statusResponse.json();
        if (state.closed || typeof state.started !== 'boolean') throw new Error(CONNECTION_ERROR);
        if (state.started) {
          if (![state.deadline_at, state.server_now].every(n => typeof n === 'number' && Number.isFinite(n))) throw new Error(CONNECTION_ERROR);
          clearTimeout(deadlineTimer);
          const remainingMs = Math.max(0, (state.deadline_at - state.server_now) * 1000 - (performance.now() - observedAt));
          deadlineTimer = setTimeout(() => { h.onStatus('idle'); h.onError('음성 대화 이용 시간이 끝났어요. 글 대화로 이어갈 수 있어요.'); close(); }, remainingMs);
          break;
        }
        await new Promise<void>(resolve => setTimeout(resolve, 200));
      }
    }
    return {
      get hasMic() { return Boolean(mic); }, get microphoneError() { return microphoneError; },
      // Text conversations use /api/chat. Live accepts context, not Realtime conversation.item.create.
      sendText(text) { send({ type: "session.thinking.append", delegation_id: null, content: JSON.stringify({ role: "user", content: text.slice(0, 8000) }) }); },
      setMic(on) { requestedMic = on; applyMic(); if (status !== "speaking") updateStatus(on && mic ? "listening" : "idle"); },
      setSound(on) { requestedSound = on; audio.muted = contextMuted || !on; if (!on) h.onOutputLevel?.(0, "rest"); }, close,
    };
  } catch (error) { close(); cleanup(); throw error; }
}
