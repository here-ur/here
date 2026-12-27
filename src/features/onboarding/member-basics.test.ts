import assert from "node:assert/strict";
import test from "node:test";
import { signedIn, withFakeApi } from "../../lib/fake-api.ts";
import {
  birthDigits, formatBirthDate, hasBasicsDisplayHint, isUnderAge, needsMemberBasics, parseBirthDate,
  saveMemberBasics, seoulToday, setBasicsDisplayHint,
} from "./member-basics.ts";

test("오늘 날짜는 한국 시간으로 잰다", () => {
  assert.equal(seoulToday(Date.UTC(2026, 10, 16, 14, 59)), "2026-11-16");
  assert.equal(seoulToday(Date.UTC(2026, 10, 16, 15, 0)), "2026-11-17");
});

test("생년월일 8자리는 실제 있는 날짜만 받는다", () => {
  const today = "2026-11-17";
  assert.equal(birthDigits("1999. 01. 01"), "19990101");
  assert.equal(birthDigits("2000-02-29123"), "20000229");
  assert.equal(parseBirthDate("19990101", today), "1999-01-01");
  assert.equal(parseBirthDate("1999.01.01", today), "1999-01-01");
  assert.equal(parseBirthDate("20000229", today), "2000-02-29", "윤년 2월 29일");
  for (const bad of ["", "1999011", "199901011", "19990230", "19991301", "19990100", "21000101", "20261118", "18991231", "1999a0101"]) {
    assert.equal(parseBirthDate(bad, today), null, bad);
  }
  assert.equal(parseBirthDate("20261117", today), "2026-11-17", "오늘까지는 날짜로는 맞다(나이는 따로 확인)");
});

test("만 14세는 생일 당일부터, 2월 29일생은 평년 2월 28일부터", () => {
  assert.equal(isUnderAge("2012-11-17", "2026-11-17"), false);
  assert.equal(isUnderAge("2012-11-18", "2026-11-17"), true);
  assert.equal(isUnderAge("1990-01-01", "2026-11-17"), false);
  assert.equal(isUnderAge("2012-02-29", "2026-02-27"), true);
  assert.equal(isUnderAge("2012-02-29", "2026-02-28"), false);
  assert.equal(formatBirthDate("1999-01-01"), "1999년 1월 1일");
});

test("서버가 물어야 한다고 한 회원에게만 묻는다", async () => {
  const ask = async (basicsNeeded: boolean) => {
    let result: { needed: boolean } | undefined;
    await withFakeApi(() => ({ body: { status: "member", withdrawalDeadline: null, basicsNeeded } }), async () => { result = await needsMemberBasics(signedIn("member-a"), "member-a"); });
    return result;
  };
  assert.deepEqual(await ask(true), { needed: true });
  assert.deepEqual(await ask(false), { needed: false });
});

test("조회 실패나 회원이 아닌 답은 묻지 않아도 되는 것으로 넘기지 않고 오류로 알린다", async () => {
  const ask = (reply: { status?: number; body: unknown }) => withFakeApi(() => reply, async () => { await needsMemberBasics(signedIn("member-a"), "member-a"); });
  await assert.rejects(ask({ status: 503, body: {} }), /basics_unavailable/);
  await assert.rejects(ask({ body: { status: "not_registered", basicsNeeded: false } }), /basics_member_missing/);
});

test("저장은 서버가 받았거나 거절한 이유를 그대로 돌려준다", async () => {
  const save = async (status: number, body?: unknown) => {
    let result: string | undefined;
    const calls = await withFakeApi(() => ({ status, body }), async () => { result = await saveMemberBasics(signedIn("member-a"), "female", "1990-01-01"); });
    assert.deepEqual(calls, [{ method: "PUT", path: "/api/member/basics", body: { gender: "female", birthDate: "1990-01-01" } }]);
    return result;
  };
  assert.equal(await save(204), "ok");
  assert.equal(await save(400, { code: "under_14" }), "under_14");
  assert.equal(await save(400, { code: "invalid" }), "invalid");
  assert.equal(await save(403, {}), "not_member");
  await assert.rejects(save(503, {}), /basics_save_failed/);
  await assert.rejects(save(400, {}), /basics_save_failed/);
});

test("다시 묻지 않는 표시는 계정별로 이 기기에만 남는다", () => {
  const store = new Map<string, string>();
  const storage = { getItem: (k: string) => store.get(k) ?? null, setItem: (k: string, v: string) => { store.set(k, v); }, removeItem: (k: string) => { store.delete(k); } };
  assert.equal(hasBasicsDisplayHint(storage, "member-a"), false);
  setBasicsDisplayHint(storage, "member-a");
  assert.equal(hasBasicsDisplayHint(storage, "member-a"), true);
  assert.equal(hasBasicsDisplayHint(storage, "member-b"), false);
  assert.equal(hasBasicsDisplayHint(storage, ""), false);
  assert.equal(hasBasicsDisplayHint(undefined, "member-a"), false);
});

test("무대가 넘긴 답을 저장할 값으로 바꾼다", async () => {
  const { basicsFromAnswers } = await import("./member-basics.ts");
  assert.deepEqual(basicsFromAnswers({ gender: "여성", birth: "1999년 1월 1일" }, "2026-11-19"), { gender: "female", birthDate: "1999-01-01" });
  assert.deepEqual(basicsFromAnswers({ gender: "남성", birth: "2000년 12월 31일" }, "2026-11-19"), { gender: "male", birthDate: "2000-12-31" });
  assert.deepEqual(basicsFromAnswers({ gender: "선택하고 싶지 않아요", birth: "1999년 1월 1일" }, "2026-11-19"), { gender: "undisclosed", birthDate: "1999-01-01" });
  assert.equal(basicsFromAnswers({ gender: "고르지 않을래요", birth: "1999년 1월 1일" }, "2026-11-19"), null);
  assert.equal(basicsFromAnswers({ gender: "여성", birth: "2001년 2월 30일" }, "2026-11-19"), null);
  assert.equal(basicsFromAnswers({ gender: "여성" }, "2026-11-19"), null);
});
