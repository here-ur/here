/** 음성 대화 중 화면 아래 이퀄라이저를 위한 마이크 입력 크기 측정.
 * 기기 안에서 소리의 크기(주파수 대역별 세기)만 재서 그림에 쓴다. 녹음·저장·전송하지 않고 스피커에도 연결하지 않는다.
 * 마이크가 꺼져 있으면(track.enabled = false) 무음이라 막대는 가라앉는다. */

/** 이퀄라이저가 쓰는 대역 수. 사람 목소리 대역(약 150Hz~4.2kHz)을 로그 간격으로 나눈다.
 * 150Hz 아래는 목소리마다 비어 있기 쉬워서(가운데 막대가 꺼져 보임) 뺐다. */
export const INPUT_BANDS = 36;

/** 대역마다 FFT 칸 범위 [시작, 끝)를 돌려준다. 낮은 대역이 한 칸보다 좁으면 한 칸을 쓴다. */
export function bandRanges(sampleRate: number, fftSize: number, count = INPUT_BANDS, low = 150, high = 4200): Array<[number, number]> {
  const binHz = sampleRate / fftSize, bins = fftSize / 2;
  const ranges: Array<[number, number]> = [];
  let previous = Math.max(1, Math.floor(low / binHz));
  for (let band = 1; band <= count; band++) {
    const edge = low * Math.pow(high / low, band / count);
    const end = Math.min(bins, Math.max(previous + 1, Math.round(edge / binHz)));
    ranges.push([previous, end]);
    previous = end;
  }
  return ranges;
}

/** 대역별 세기(0~1)를 부드럽게 따라간다: 커질 때는 빠르게(35ms), 작아질 때는 천천히(140ms).
 * `active`가 아니면(주변 소음 수준) 0으로 가라앉힌다. previous를 고쳐 쓰고 돌려준다. */
export function bandLevels(spectrumDb: ArrayLike<number>, ranges: Array<[number, number]>, previous: Float32Array, elapsedMs: number, active: boolean): Float32Array {
  const elapsed = Math.min(100, Math.max(0, elapsedMs));
  for (let band = 0; band < ranges.length; band++) {
    const [start, end] = ranges[band];
    let peak = -Infinity;
    for (let bin = start; bin < end; bin++) if (spectrumDb[bin] > peak) peak = spectrumDb[bin];
    // -78dB 아래는 0, -28dB 위는 1. 높은 대역은 원래 작게 나와서 조금 올려 준다.
    const lifted = peak + (band / ranges.length) * 10;
    const target = active && Number.isFinite(lifted) ? Math.min(1, Math.max(0, (lifted + 78) / 50)) : 0;
    const smooth = 1 - Math.exp(-elapsed / (target > previous[band] ? 35 : 140));
    const next = previous[band] + (target - previous[band]) * smooth;
    previous[band] = next < 0.01 ? 0 : next;
  }
  return previous;
}

/** 소리가 있는지(주변 소음보다 큰지) 시간 영역 표본의 RMS로 본다. */
export function inputActive(samples: ArrayLike<number>): boolean {
  let energy = 0;
  for (let i = 0; i < samples.length; i++) energy += samples[i] * samples[i];
  return Math.sqrt(energy / Math.max(1, samples.length)) > 0.006;
}

export function createInputAudioMeter(onLevels: (bands: Float32Array) => void) {
  let context: AudioContext | undefined;
  let source: MediaStreamAudioSourceNode | undefined;
  let analyser: AnalyserNode | undefined;
  let frame = 0, last = 0, closed = false;
  const bands = new Float32Array(INPUT_BANDS);
  const reset = () => { bands.fill(0); onLevels(bands); };
  const resume = () => { if (!closed && context?.state === "suspended") void context.resume().catch(() => {}); };
  return {
    attach(stream: MediaStream) {
      if (closed) return;
      try {
        // 그림용 분석이 음성 연결을 막으면 안 된다: 실패하면 조용히 막대만 쉰다.
        context ??= new AudioContext();
        cancelAnimationFrame(frame);
        source?.disconnect(); analyser?.disconnect();
        analyser = context.createAnalyser();
        analyser.fftSize = 1024;
        analyser.smoothingTimeConstant = 0.5;
        source = context.createMediaStreamSource(stream);
        source.connect(analyser); // 출력(스피커)에는 연결하지 않는다.
        const spectrum = new Float32Array(analyser.frequencyBinCount);
        const samples = new Float32Array(analyser.fftSize);
        const ranges = bandRanges(context.sampleRate, analyser.fftSize);
        last = 0;
        const tick = (time: number) => {
          if (closed || !analyser) return;
          const elapsed = last ? time - last : 16;
          last = time;
          if (context?.state === "running" && !document.hidden) {
            analyser.getFloatTimeDomainData(samples);
            analyser.getFloatFrequencyData(spectrum);
            onLevels(bandLevels(spectrum, ranges, bands, elapsed, inputActive(samples)));
          } else if (bands.some(Boolean)) reset();
          frame = requestAnimationFrame(tick);
        };
        resume();
        frame = requestAnimationFrame(tick);
      } catch { reset(); }
    },
    close() {
      if (closed) return;
      closed = true;
      if (frame) cancelAnimationFrame(frame);
      source?.disconnect(); analyser?.disconnect();
      if (context) void context.close().catch(() => {});
      reset();
    },
  };
}
