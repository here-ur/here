import assert from "node:assert/strict";
import test from "node:test";
import { INPUT_BANDS, bandLevels, bandRanges, inputActive } from "./input-audio-meter.ts";

test("대역은 목소리 범위를 빈틈·겹침 없이 로그 간격으로 나눈다", () => {
  const ranges = bandRanges(48000, 1024);
  assert.equal(ranges.length, INPUT_BANDS);
  for (let i = 0; i < ranges.length; i++) {
    assert.ok(ranges[i][1] > ranges[i][0], "대역마다 한 칸 이상");
    if (i) assert.equal(ranges[i][0], ranges[i - 1][1], "앞 대역 끝에서 이어진다");
  }
  const binHz = 48000 / 1024;
  assert.ok(ranges[0][0] * binHz <= 160);
  assert.ok(Math.abs(ranges.at(-1)![1] * binHz - 4200) < binHz * 1.5);
  // 높은 대역일수록 넓다
  assert.ok(ranges.at(-1)![1] - ranges.at(-1)![0] > ranges[0][1] - ranges[0][0]);
});

test("세기는 클 때 빠르게 오르고 작아지면 천천히 가라앉으며, 소리가 없으면 0이 된다", () => {
  const ranges = bandRanges(48000, 1024);
  const loud = new Float32Array(512).fill(-30), quiet = new Float32Array(512).fill(-120);
  const bands = new Float32Array(INPUT_BANDS);
  bandLevels(loud, ranges, bands, 16, true);
  const afterOne = bands[0];
  assert.ok(afterOne > 0.3 && afterOne < 1, "한 프레임에 다 오르지는 않는다");
  for (let i = 0; i < 20; i++) bandLevels(loud, ranges, bands, 16, true);
  assert.ok(bands[0] > 0.9);
  assert.ok(bands.every(value => value >= 0 && value <= 1));
  const peak = bands[0];
  bandLevels(quiet, ranges, bands, 16, true);
  assert.ok(bands[0] < peak && bands[0] > peak * 0.8, "내려갈 때는 천천히");
  // 주변 소음 수준(active=false)이면 스펙트럼이 커도 0으로 가라앉는다.
  for (let i = 0; i < 80; i++) bandLevels(loud, ranges, bands, 16, false);
  assert.ok(bands.every(value => value === 0));
});

test("주변 소음과 말소리를 RMS로 가른다", () => {
  assert.equal(inputActive(new Float32Array(1024).fill(0.002)), false);
  assert.equal(inputActive(new Float32Array(1024).fill(0.05)), true);
  assert.equal(inputActive(new Float32Array(0)), false);
});
