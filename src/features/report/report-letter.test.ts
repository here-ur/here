import assert from "node:assert/strict";
import test from "node:test";
import type { Session } from "../../lib/log.ts";
import type { DayStat } from "../../lib/report.ts";
import { ReportLetterError, letterAfter, letterPlan, letterWeek, requestReportLetter } from "./report-letter.ts";

const at = (m: number, d: number, h = 12) => new Date(2026, m - 1, d, h).getTime();
const NOW = at(11, 5, 21); // 목요일. 이번 주는 11월 1일(일)부터, 지난 7일은 10월 30일부터.
const day = (date: string, patch: Partial<DayStat> = {}): DayStat => ({ date, said: 2, replies: 2, hours: Array(24).fill(0), words: {}, crisis: false, ...patch });
const session = (id: string, m: number, d: number, ...texts: string[]): Session => ({
  id, startedAt: at(m, d), messages: texts.flatMap((content, i) => [{ role: "user" as const, content, at: at(m, d) + i * 2 }, { role: "assistant" as const, content: "응", at: at(m, d) + i * 2 + 1 }]),
});
const SESSIONS = [session("old", 10, 29, "지난 7일보다 오래된 말"), session("a", 10, 30, "회의가 길었어", "기획안이 밀렸어"), session("b", 11, 5, "산책했어", "날씨가 좋더라")];

test("편지는 주마다 한 통: 그 주 일요일 날짜로 묶는다", () => {
  assert.equal(letterWeek(NOW), "2026-11-01");
  assert.equal(letterWeek(at(11, 1, 0)), "2026-11-01");
  assert.equal(letterWeek(at(10, 31, 23)), "2026-10-25");
});

test("오늘까지 7일 동안 내가 한 말만 날짜별로 보낸다", () => {
  assert.deepEqual(letterPlan(null, [], SESSIONS, NOW), { kind: "ask", days: [{ date: "2026-10-30", text: "회의가 길었어\n기획안이 밀렸어" }, { date: "2026-11-05", text: "산책했어\n날씨가 좋더라" }] });
  // 지난주 편지는 이번 주에 쓰지 않는다.
  assert.equal(letterPlan({ week: "2026-10-25", text: "지난주 편지" }, [], SESSIONS, NOW).kind, "ask");
  const long = letterPlan(null, [], [session("long", 11, 4, "가".repeat(3000))], NOW);
  assert.ok(long.kind === "ask" && long.days[0].text.length === 2000);
});

test("이야기가 적으면 보내지 않고, 이번 주 편지가 있으면 다시 묻지 않는다", () => {
  assert.equal(letterPlan(null, [], [], NOW).kind, "short");
  assert.equal(letterPlan(null, [], [session("one", 11, 5, "응")], NOW).kind, "short");
  assert.equal(letterPlan({ week: "2026-11-01", text: "편지" }, [], SESSIONS, NOW).kind, "done");
});

test("힘든 이야기가 있던 주는 받아 둔 편지가 있어도 보내지 않고 위기로 돌려준다", () => {
  const stored = { week: "2026-11-01", text: "편지" };
  assert.equal(letterPlan(stored, [day("2026-11-03", { crisis: true })], SESSIONS, NOW).kind, "crisis");
  assert.equal(letterPlan(stored, [], [...SESSIONS, session("c", 11, 4, "요즘 죽고 싶어")], NOW).kind, "crisis");
  assert.equal(letterPlan({ week: "2026-11-01", crisis: true }, [], SESSIONS, NOW).kind, "crisis");
  // 지난 7일 밖의 위기 날은 이번 편지를 막지 않는다.
  assert.equal(letterPlan(null, [day("2026-10-20", { crisis: true })], SESSIONS, NOW).kind, "ask");
});

test("실패하거나 쓸 말이 없던 요청은 6시간 뒤에 다시 묻고, 한 주에 세 번까지만 묻는다", () => {
  const failed = letterAfter(null, null, NOW);
  assert.deepEqual(failed, { week: "2026-11-01", tried: NOW, tries: 1 });
  assert.equal(letterPlan(failed, [], SESSIONS, NOW + 60_000).kind, "wait");
  const later = NOW + 6 * 60 * 60 * 1000;
  assert.equal(letterPlan(failed, [], SESSIONS, later).kind, "ask");
  const third = letterAfter(letterAfter(failed, { letter: null, crisis: false }, later), null, later);
  assert.equal(third.tries, 3);
  assert.equal(letterPlan(third, [], SESSIONS, at(11, 7, 21)).kind, "wait");
  assert.deepEqual(letterAfter(failed, { letter: "편지", crisis: false }, later), { week: "2026-11-01", text: "편지", tried: later, tries: 2 });
  assert.deepEqual(letterAfter(failed, { letter: "편지", crisis: true }, later), { week: "2026-11-01", crisis: true, tried: later, tries: 2 });
  // 주가 바뀌면 횟수를 새로 센다.
  assert.equal(letterAfter(third, null, at(11, 8, 9)).tries, 1);
});

test("편지 요청은 같은 출처로 날짜와 내 말, 이름만 보낸다", async (t) => {
  t.mock.method(globalThis, "fetch", async (input: Parameters<typeof fetch>[0], init?: RequestInit) => {
    assert.equal(input, "/api/report-letter");
    assert.equal(init?.credentials, "same-origin");
    assert.deepEqual(init?.headers, { "Content-Type": "application/json", Authorization: "Bearer member-token" });
    assert.deepEqual(JSON.parse(init?.body as string), { days: [{ date: "2026-10-30", text: "회의가 길었어" }], nickname: "민주" });
    return Response.json({ letter: " 회의 얘기 들려줘서 고마워. ", crisis: false });
  });
  assert.deepEqual(await requestReportLetter([{ date: "2026-10-30", text: "회의가 길었어" }], "민주", undefined, "member-token"), { letter: "회의 얘기 들려줘서 고마워.", crisis: false });
});

test("위기 응답과 빈·너무 긴 편지는 글 없이 돌려주고, 실패는 상태 코드와 함께 던진다", async (t) => {
  const answers: unknown[] = [{ letter: "남기면 안 되는 글", crisis: true }, { letter: null, crisis: false }, { letter: "가".repeat(201), crisis: false }];
  const mock = t.mock.method(globalThis, "fetch", async () => Response.json(answers.shift()));
  const days = [{ date: "2026-10-30", text: "회의" }];
  assert.deepEqual(await requestReportLetter(days), { letter: null, crisis: true });
  assert.deepEqual(await requestReportLetter(days), { letter: null, crisis: false });
  assert.deepEqual(await requestReportLetter(days), { letter: null, crisis: false });
  assert.equal(JSON.parse(mock.mock.calls[0].arguments[1]?.body as string).nickname, undefined);
  mock.mock.mockImplementation(async () => Response.json({ error: "지금은 요청이 많아요." }, { status: 429 }));
  await assert.rejects(requestReportLetter(days), (error: unknown) => error instanceof ReportLetterError && error.status === 429 && error.message === "지금은 요청이 많아요.");
  mock.mock.mockImplementation(async () => Response.json({ letter: 3 }));
  await assert.rejects(requestReportLetter(days), ReportLetterError);
});
