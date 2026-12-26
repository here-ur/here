import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  applyPreferenceChanges, extractPreferenceChanges, extractPreferenceFeedback, isLearnedPreferences,
  type LearnedPreferences,
} from './learned-preferences.ts';

const listen = {key:'support', value:'listen_first'} as const;
const advice = {key:'support', value:'advice_welcome'} as const;
const welcome = {key:'suggestions', value:'welcome'} as const;
const onRequest = {key:'suggestions', value:'on_request'} as const;
const forgetSupport = {key:'support', value:null} as const;
const forgetSuggestions = {key:'suggestions', value:null} as const;

test('연속 대화에서 평소 선호를 저장하고 오늘만의 요청을 거친 뒤 정정·삭제한다', () => {
  let preferences: LearnedPreferences = {};
  const turns: [string, LearnedPreferences][] = [
    ['오늘은 그냥 들어줘.', {}],
    ['평소에는 해결책부터 말해 주는 것보다 내 얘기를 먼저 들어주는 게 좋아.', {support:'listen_first'}],
    ['팀에서 내 말이 자꾸 잘려.', {support:'listen_first'}],
    ['오늘은 예외야. 다음 회의에서 해 볼 방법 하나만 알려줘.', {support:'listen_first'}],
    ['생각이 바뀌었어. 앞으로는 내가 고민을 말하면 먼저 방법 하나를 제안해 줘.', {support:'advice_welcome'}],
    ['요즘 회의만 끝나면 진이 빠져.', {support:'advice_welcome'}],
    ['그 대화 방식 선호는 잊어줘.', {}],
  ];
  for (const [utterance, expected] of turns) {
    preferences = applyPreferenceChanges(preferences, extractPreferenceChanges(utterance));
    assert.deepEqual(preferences, expected, utterance);
  }
});

test('경청·조언과 먼저 제안하는 방식을 별도 항목으로 해석한다', () => {
  for (const [utterance, expected] of [
    ['저는 해결책을 먼저 알려 주시는 게 좋아요.', advice],
    ['난 조언보다 그냥 들어 주는 게 편해.', listen],
    ['난 조언보다 공감이 좋아.', listen],
    ['앞으로는 조언부터 하지 말고 그냥 들어줘.', listen],
    ['앞으로 내가 먼저 물어볼 때만 조언해 줘.', listen],
    ['저는 먼저 제안받는 게 편해요.', welcome],
    ['앞으론 먼저 추천해 줘.', welcome],
    ['난 먼저 추천해 주는 건 부담스러워.', onRequest],
    ['앞으로 제안은 먼저 하지 마.', onRequest],
    ['다음부터는 내가 물어볼 때만 추천해 줘.', onRequest],
  ] as const) assert.deepEqual(extractPreferenceChanges(utterance), [expected], utterance);
});

test('일회 요청·막연한 반응·인용·남의 선호·사용자의 행동·이중부정을 기억하지 않는다', () => {
  for (const utterance of [
    '오늘은 그냥 들어줘.', '조언해줘.', '추천해줘.', '응', '어', '좋아', '아니',
    '친구가 앞으로는 먼저 조언해 달래.', '내 친구는 평소에 조언보다 들어 주는 게 좋대.',
    '앞으론 먼저 제안해 줘. 라고 친구가 말했어.', '앞으로 먼저 추천해 줘. 친구가 말한 대사야.',
    '친구가 “앞으로는 먼저 추천해 줘.”라고 했어.', '이런 식으로 말했어. 앞으로 먼저 추천해 줘.',
    '평소에 조언을 받는 게 좋다는 건 아니야.', '평소에 먼저 제안받는 게 싫지는 않아.',
    '난 내가 먼저 추천해 주는 게 좋아.', '저는 추천하는 걸 좋아해요.',
    '나는 남에게 조언하는 걸 좋아해.', '나는 조언해 주는 걸 좋아해.',
    '그렇게 말하면 내가 좋겠어?', '나는 먼저 추천해 주는 게 좋아?!',
    '오늘만 먼저 추천해 줘.', '오늘은 예외야. 그냥 들어주는 게 좋아.',
    '방법을 말해 줘서 고마워.', '그 얘기 들어줘서 고마워.', '추천한 노래 좋아.',
    '내가 원할 때만 해 줘.', '앞으로 물어볼 때만 해줘.', '내 선호는 뭐게?',
    '내가 음악 듣는 걸 좋아해.', '이제는 그거 잘 모르겠어.',
  ]) {
    assert.deepEqual(extractPreferenceChanges(utterance), [], utterance);
    assert.deepEqual(extractPreferenceFeedback(utterance), [], utterance);
  }
});

test('망각은 명시한 대상만 지우고 한 발화의 마지막 정정을 따른다', () => {
  const original: LearnedPreferences = {support:'advice_welcome', suggestions:'welcome'};
  assert.deepEqual(extractPreferenceChanges('그 대화 방식 선호는 잊어줘.'), [forgetSupport, forgetSuggestions, {key:"speech",value:null}, {key:"address",value:null}, {key:"humor",value:null}]);
  const changes = extractPreferenceChanges('내 추천 선호는 지워줘.');
  assert.deepEqual(changes, [forgetSuggestions]);
  assert.deepEqual(applyPreferenceChanges(original, changes), {support:'advice_welcome'});
  assert.deepEqual(original, {support:'advice_welcome', suggestions:'welcome'});
  assert.deepEqual(extractPreferenceChanges('조언에 대한 선호는 이제 잊어줘.'), [forgetSupport]);
  assert.deepEqual(extractPreferenceChanges('내가 조언을 좋아한다고 했던 건 잊어줘.'), [forgetSupport]);
  assert.deepEqual(extractPreferenceChanges('내가 추천을 선호한다고 한 건 잊어줘.'), [forgetSuggestions]);
  assert.deepEqual(extractPreferenceChanges('친구가 추천을 선호한다고 한 건 잊어줘.'), []);
  assert.deepEqual(extractPreferenceChanges('친구의 추천 취향은 잊어줘.'), []);
  assert.deepEqual(extractPreferenceChanges('그 얘기는 잊어줘.'), []);
  assert.deepEqual(extractPreferenceChanges('앞으로 먼저 제안해 줘. 아니, 다음부터는 내가 물어볼 때만 추천해 줘.'), [onRequest]);
});

test('피드백은 특정 응답 방식과 그 방식에 대한 본인의 평가가 함께 있어야 한다', () => {
  for (const [utterance, expected] of [
    ['먼저 추천해 주니까 편했어.', welcome],
    ['방금 먼저 제안해 줘서 좀 편하더라.', welcome],
    ['방법을 정리해 주니까 도움 됐어.', advice],
    ['그냥 들어줘서 한결 편했어.', listen],
    ['먼저 추천하니까 부담스러웠어.', onRequest],
    ['그렇게 먼저 추천해 주니까 불편했어.', onRequest],
  ] as const) {
    assert.deepEqual(extractPreferenceFeedback(utterance), [expected], utterance);
    assert.deepEqual(extractPreferenceChanges(utterance), [], utterance);
  }
  for (const utterance of [
    '응.', '좋았어.', '그랬구나.', '그냥 들어줘서 고마워.', '먼저 추천해줘서 고마워.',
    '친구가 먼저 추천해주니까 편했어.', '내가 먼저 추천하니까 편했어.',
    '그 노래가 편했어.', '그냥 들어줘서 걔가 편했대.', '방법을 정리해 주니까 도움이 안 됐어.',
    '먼저 추천하니까 좋았다는 말은 아니야.', '먼저 추천하니까 부담스럽지 않았어.',
    '오늘만 예외야. 먼저 추천해 주니까 편했어.', '앞으로는 방법을 정리해 줘.',
    '다음에 먼저 추천해 주면 좋을까?', '방법을 정리해 주니까 도움이 됐어?',
  ]) assert.deepEqual(extractPreferenceFeedback(utterance), [], utterance);
});

test('명시적 변경·망각이 같은 항목의 피드백에 우선하며 관찰이 엇갈리면 보류한다', () => {
  const corrected = '먼저 추천해 주니까 편했어. 앞으로는 내가 원할 때만 추천해 줘.';
  assert.deepEqual(extractPreferenceChanges(corrected), [onRequest]);
  assert.deepEqual(extractPreferenceFeedback(corrected), []);
  assert.deepEqual(extractPreferenceFeedback('방법을 정리해 주니까 도움 됐어. 내 조언 선호는 잊어줘.'), []);
  assert.deepEqual(extractPreferenceFeedback('방법을 정리해 주니까 도움 됐어. 내 추천 선호는 잊어줘.'), [advice]);
  assert.deepEqual(extractPreferenceFeedback('먼저 추천하면 편했어. 그냥 들어줘서 한결 편했어.'), [listen]);
  assert.deepEqual(extractPreferenceFeedback('먼저 추천해 주니까 편했어. 먼저 추천하니까 부담스러웠어.'), []);
  assert.deepEqual(extractPreferenceFeedback('먼저 추천해 주니까 편했어. 먼저 추천해 주니까 정말 편했어.'), [welcome]);
});

test('복호화한 객체에서 허용된 열거값만 받는다', () => {
  for (const valid of [{}, {support:'listen_first'}, {suggestions:'on_request'}, {support:'advice_welcome', suggestions:'welcome'}]) {
    assert.equal(isLearnedPreferences(valid), true);
  }
  for (const invalid of [undefined, null, [], new Date(), 'listen_first', {text:'raw'}, {support:null}, {support:'welcome'}, {support:'advice_welcome', unrelated:true}]) {
    assert.equal(isLearnedPreferences(invalid), false);
  }
});

test('들어 줘서 진정하기 수월했다는 말은 관찰로만 쓰고 부정·제삼자 경험은 학습하지 않는다', () => {
  const feedback = '들어줘서 내 마음을 추스르기가 훨씬 수월했어.';
  assert.deepEqual(extractPreferenceChanges(feedback), []);
  assert.deepEqual(extractPreferenceFeedback(feedback), [{key:'support', value:'listen_first'}]);
  for (const other of ['들어줘서 내 마음을 추스르기가 쉬웠던 건 아니야.', '친구가 들어줘서 내 마음을 추스르기가 수월했어.']) {
    assert.deepEqual(extractPreferenceFeedback(other), []);
  }
});

test('거리감은 직접 한 요청에서만 배우고 거절한 이름 자체는 저장하지 않는다', () => {
  for (const sentence of ['그냥 반말하는 사람도 있더라', '친구가 존댓말로 해달래', '동생을 막내라고 부르지 마',
    '오늘은 농담하지 마', '“농담하지 마”라고 하던데', '반말해도 돼?', '오늘은 예외야. 말 놔.', '고민할 때 농담하지 마', 'ㅋㅋ']) {
    assert.deepEqual(extractPreferenceChanges(sentence), [], sentence);
  }
  assert.deepEqual(extractPreferenceChanges('나를 뽀삐라고 부르지 마'), [{key:'address', value:'omit'}]);
  assert.deepEqual(extractPreferenceChanges('나 “찐친”이라고 부르지 마.'), [{key:'address', value:'omit'}]);
  assert.deepEqual(extractPreferenceChanges('존댓말 쓰지 마'), [{key:'speech', value:'casual'}]);
  assert.deepEqual(extractPreferenceChanges('나 놀리지 마'), [{key:'humor',value:'no_teasing'}]);
  assert.deepEqual(extractPreferenceChanges('반말하지 마. 우리 그냥 말 놓자.'), [{key:'speech',value:'casual'}]);
  assert.deepEqual(extractPreferenceChanges('말투 설정 지워줘'), [{key:'speech',value:null}]);
  assert.equal(isLearnedPreferences({speech:'polite',address:'omit',humor:'off'}), true);
  assert.equal(isLearnedPreferences({address:'ignored text'}), false);
});
