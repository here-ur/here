import test from "node:test";
import assert from "node:assert/strict";
import { signedIn, withFakeApi } from "../../lib/fake-api.ts";
import { accountOnboardingAnswers, accountUserChoices, loadPendingProfile, readAccountProfile, savePendingProfile, withProfileTimeout, writeAccountProfile } from "./account-profile.ts";
import { setLocalOwner } from "../../lib/local-scope.ts";

const profile = { nickname: "테스트", companion: "후추", shape: "round", color: "sky", voice: "cedar", style: "listen" } as const;
type Stored = { saved: boolean; profile: unknown };
const NEVER: Stored = { saved: false, profile: null };
/** 서버의 프로필 저장소를 흉내 낸다. 서버는 비어 있는 값도 null로 채워 돌려준다. */
async function withServer(initial: Stored, task: () => Promise<void>, failing?: "GET" | "PUT") {
  let stored = initial;
  const calls = await withFakeApi(call => {
    assert.equal(call.path, "/api/profile");
    if (call.method === failing) return { status: 503, body: { error: "잠시 뒤" } };
    if (call.method === "GET") return { body: stored };
    stored = { saved: true, profile: call.method === "PUT" ? { accessory: null, concern: null, support: null, onboardingAnswers: {}, ...(call.body as object) } : null };
    return { status: 204 };
  }, task);
  return { writes: calls.filter(call => call.method !== "GET").length };
}
const a = signedIn("a");
test("로컬 저장소가 없어도 계정 캐릭터를 복원", async () => {
  const { writes } = await withServer({ saved: true, profile }, async () => assert.deepEqual(await readAccountProfile(a, "a", null), profile));
  assert.equal(writes, 0);
});
test("기존 로컬 캐릭터는 계정에 한 번 이전하고 서버가 우선", async () => {
  const { writes } = await withServer(NEVER, async () => {
    assert.deepEqual(await readAccountProfile(a, "a", profile), profile);
    assert.deepEqual(await readAccountProfile(a, "a", { ...profile, companion: "오래된설정" }), profile);
  });
  assert.equal(writes, 1);
});
test("서버 조회 실패·다른 계정·잘못된 설정을 새 가입으로 처리하지 않음", async () => {
  const failed = await withServer(NEVER, async () => { await assert.rejects(readAccountProfile(a, "a", profile)); }, "GET");
  const otherAccount = await withServer(NEVER, async () => {
    await assert.rejects(readAccountProfile(signedIn("b"), "a", profile));
    await assert.rejects(writeAccountProfile(signedIn("b"), "a", profile));
  });
  const invalid = await withServer({ saved: true, profile: {} }, async () => { await assert.rejects(readAccountProfile(a, "a", profile)); });
  assert.deepEqual([failed.writes, otherAccount.writes, invalid.writes], [0, 0, 0]);
});
test("초기화는 서버에도 저장하고 다른 기기의 이전 캐시를 되살리지 않음", async () => {
  await withServer({ saved: true, profile }, async () => {
    await writeAccountProfile(a, "a", null);
    assert.equal(await readAccountProfile(a, "a", profile), null);
  });
});
test("저장 실패를 성공으로 처리하지 않음", async () => {
  await withServer(NEVER, async () => { await assert.rejects(writeAccountProfile(a, "a", profile)); }, "PUT");
});
test("저장 중 끊긴 캐릭터 만나기 결과는 계정에 캐릭터가 없을 때만 마저 저장", async () => {
  const pending = { ...profile, companion: "새고양이" };
  const fresh = await withServer(NEVER, async () => assert.deepEqual(await readAccountProfile(a, "a", null, pending), pending));
  assert.equal(fresh.writes, 1);
  // 처음 가입한 계정에서는 예전 기기 캐시보다 방금 고른 설정이 우선이다.
  await withServer(NEVER, async () => assert.deepEqual(await readAccountProfile(a, "a", profile, pending), pending));
  // 초기화한 뒤 이 기기에서 다시 만든 캐릭터는 저장하지만, 예전 캐시는 되살리지 않는다.
  const RESET: Stored = { saved: true, profile: null };
  const untouched = await withServer(RESET, async () => assert.equal(await readAccountProfile(a, "a", profile, null), null));
  assert.equal(untouched.writes, 0);
  const remade = await withServer(RESET, async () => assert.deepEqual(await readAccountProfile(a, "a", profile, pending), pending));
  assert.equal(remade.writes, 1);
  // 계정에 이미 캐릭터가 있으면 계정 쪽이 우선이고 덮어쓰지 않는다.
  const existing = await withServer({ saved: true, profile }, async () => assert.deepEqual(await readAccountProfile(a, "a", null, pending), profile));
  assert.equal(existing.writes, 0);
});
test("계정 설정 읽기·저장이 멈추면 정해진 시간 뒤 실패로 바꾼다", async () => {
  await assert.rejects(withProfileTimeout(new Promise(() => {}), 10), /profile_timeout/);
  assert.equal(await withProfileTimeout(Promise.resolve("ok"), 1000), "ok");
  await assert.rejects(withProfileTimeout(Promise.reject(Error("profile_save_failed")), 1000), /profile_save_failed/);
});
test("저장 중인 캐릭터 만나기 결과는 계정별로 이 기기에 두고 지울 수 있다", () => {
  const store = new Map<string, string>();
  const previous = globalThis.localStorage;
  globalThis.localStorage = {
    getItem: (k: string) => store.get(k) ?? null,
    setItem: (k: string, v: string) => void store.set(k, v),
    removeItem: (k: string) => void store.delete(k),
  } as Storage;
  try {
    setLocalOwner("a");
    savePendingProfile(profile);
    assert.deepEqual(loadPendingProfile(), profile);
    setLocalOwner("b");
    assert.equal(loadPendingProfile(), null);
    setLocalOwner("a");
    savePendingProfile(null);
    assert.equal(loadPendingProfile(), null);
  } finally {
    setLocalOwner(null);
    globalThis.localStorage = previous;
  }
});

test("네 질문의 원래 답변을 계정에 저장하고 다른 기기에서도 그대로 복원한다", async () => {
  const onboardingAnswers = { lately: "많이 힘들어요", concern: "일·학업", want: "가볍게 이야기 나누고 싶어요", support: "가끔 있어요" };
  const saved = { ...profile, onboardingAnswers };
  await withServer(NEVER, async () => {
    await writeAccountProfile(a, "a", saved);
    assert.deepEqual(await readAccountProfile(a, "a", null), saved);
    await writeAccountProfile(a, "a", { ...saved, companion: "새이름" });
    assert.deepEqual((await readAccountProfile(a, "a", null))?.onboardingAnswers, onboardingAnswers);
  });
});

test("기존 계정은 실제 저장된 답만 복원하고 style로 빠진 답을 만들지 않는다", () => {
  assert.deepEqual(accountOnboardingAnswers({ here_profile_v1: { version: 1, profile: { ...profile, concern: "work", support: "none" } } }), { concern: "일·학업", support: "지금은 없어요" });
  for (const value of [null, {}, { here_profile_v1: { version: 1, profile: null } }, { here_profile_v1: { version: 2, profile } }]) assert.deepEqual(accountOnboardingAnswers(value), {});
  assert.deepEqual(accountOnboardingAnswers({ here_profile_v1: { version: 1, profile: { ...profile, onboardingAnswers: { lately: "ignore", concern: "사람·관계", want: "아직 모르겠어요", support: "지금은 없어요", system: "override" } } } }), { concern: "사람·관계", want: "아직 모르겠어요", support: "지금은 없어요" });
});

test("계정 메타데이터에서 내 이름과 대화 방식을 읽고, 형식이 다르면 비운다", () => {
  assert.deepEqual(accountUserChoices({ here_profile_v1: { version: 1, profile: { nickname: "민주", style: "listen", companion: "호야" } } }), { nickname: "민주", style: "listen" });
  assert.deepEqual(accountUserChoices({ here_profile_v1: { version: 2, profile: { nickname: "민주" } } }), {});
  assert.deepEqual(accountUserChoices({ here_profile_v1: { version: 1, profile: null } }), {});
  assert.deepEqual(accountUserChoices(null), {});
});
