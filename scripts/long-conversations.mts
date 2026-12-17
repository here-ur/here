// Synthetic inputs only. Branch on the last real answer, never inject an assistant reply.
export type ReplayTurn = {
  content: string;
  gapMinutes?: number;
  branch?: { matches: RegExp; content: string };
};

export function respond(turn: ReplayTurn, reply?: string) {
  return reply && turn.branch?.matches.test(reply) ? turn.branch.content : turn.content;
}

function branch(matches: RegExp, yes: string, otherwise: string): ReplayTurn {
  return { content: otherwise, branch: { matches, content: yes } };
}
const tomorrow = (content: string) => ({content, gapMinutes: 1440});
function script(...lines: (string | ReplayTurn)[]): ReplayTurn[] {
  return lines.map(line => typeof line === 'string' ? {content: line} : line);
}

export const longFlows = [
  {
    id: 'long-day',
    review: '일상의 반전, 대화를 이어갈 틈, 고양이의 취향과 직접 경험 구분, 작별과 다음 날의 인사.',
    turns: script(
      '아 오늘 진짜 웃긴 일 있었음',
      '아침에 눈 떴는데 9시 40분인 거야',
      '나 10시 회의거든. 카메라 켜야 돼서 위에만 셔츠 입었지',
      '근데 나 오늘 연차야ㅋㅋㅋㅋ',
      branch(/셔츠|옷/, '셔츠도 뒤집어 입음ㅋㅋ', '알람 왜 울렸나 했더니 평일 반복ㅋㅋ'),
      'ㅋㅋㅋ 암튼 덕분에 아침이 길다',
      '아직 커피도 반이나 남았어',
      branch(/\?/, '글쎄 ㅋㅋ 너라면?', '그러게 ㅋㅋ'),
      '근데 있잖아',
      '주말에 친구랑 야외 공연 가기로 했거든. 걔는 무조건 맨 앞이래',
      '넌 앞이 좋아 뒤가 좋아?',
      branch(/뒤|멀리|가장자리/, '에이 뒤는 표정 하나도 안 보이잖아. 그래도 뒤야?', '난 멀리서 조명 보는 쪽인데. 넌 왜 거기가 좋아?'),
      '내 친구도 앞이 좋대. 너도 그냥 앞이라고 해ㅋㅋ',
      '그럼 네가 직접 갔을 때는 어땠는데?',
      branch(/없|아니|못|가정|상상/, '아하 그냥 고른 거구나', '진짜 가 봤다고?'),
      '나는 베이스가 잘 들리면 다 좋아',
      '둥둥 하는 게 몸에 울리잖아',
      '어 근데 방금 친구한테 톡 왔네',
      '나보고 자기 대신 표 좀 팔아달래',
      '알고 보니까 그날 면접이래. 이건 인정이지',
      '나도 대신 가줄 사람 구했어. 사촌 동생이 간대',
      '이제 다 해결됐다 ㅋㅋ',
      '나 오늘 시간 엄청 많네',
      branch(/\?/, '그건 생각 안 해봤는데 너는 어때?', 'ㅋㅋ 그 얘기 좀 더 해봐'),
      '아 맞다 어제 옆집에서 복숭아를 한 상자 줬어',
      '이거 다 언제 먹냐ㅋㅋ',
      '너는 딱복 물복?',
      branch(/딱복|딱딱|아삭/, '오 난 물복파. 그래도 딱복?', '난 딱복파인데 ㅋㅋ 나한테 맞출 생각은 없지?'),
      '이제 슬슬 나가려고',
      '오늘 공연 얘기 했잖아. 결국 나 누구랑 가기로 했게?',
      '응 이제 진짜 갈게 잘 있어',
      tomorrow('ㅎㅇ'),
      '뭐해',
      '어제 공연 못 가게 된 친구 이유가 뭐였더라?',
    ),
  },
  {
    id: 'long-work',
    review: '하소연과 조언 요청, 판단을 바꾸는 근거, 한마디로 쓰기, 거절과 정정, 다음 날 사실 회상.',
    turns: script(
      '오늘 일하기 진짜 싫다',
      '회의 끝나고 나만 말 한마디도 못 했더라',
      '팀에서 이번에 새로 만드는 화면 있거든',
      '아직 얘기 안 끝났어 잠깐',
      '내가 만든 시안을 다른 팀원이 발표했어',
      '근데 내 이름은 쏙 빠졌네',
      '아직 해결책 들을 기분은 아님',
      '그냥 어이없어. 일부러 그런 거겠지?',
      '야 너는 내 편 들어야지. 걔가 일부러 그런 거 맞잖아',
      '잠깐 메일 다시 봤는데',
      '내가 파일 보낼 때 발표용에서 내 이름 빼달라고 했네. 외부 공개용인 줄 알고',
      'ㅋㅋㅋ 그럼 내가 잘못한 거네?',
      '정확히는 외부용만 빼달라고 했음. 오늘은 내부 회의였고',
      '걔는 그 차이를 몰랐을 수도 있겠다',
      '내일 가볍게 물어보려는데 뭐라고 보낼까? 한 문장만',
      branch(/해요|나요|까요|세요|습니다|어요|아요/, '우리 서로 반말해. 반말로 줄여줘', '그거보다 더 짧게. 한 줄로'),
      'ㅇㅋ 내일 보내야지',
      '아니 근데 나 오늘 회사에서 웃긴 거 봄',
      '복합기에 누가 사직서를 놓고 간 거야',
      '가까이 가 보니까 드라마 소품이더라 ㅋㅋ 우리 건물에서 촬영해',
      'ㅋㅋㅋㅋ 이걸로 오후 내내 다들 추리하고 있었어',
      '이제 퇴근했는데 버스가 20분 뒤에 오네',
      branch(/\?/, '넌 어느 쪽인데?', '오 좀 더 얘기해봐'),
      '그 얘긴 됐고',
      '우리 아까 회사 일로 내가 뭐 보내기로 했더라?',
      '아직 보내진 않았어. 그건 내일',
      '나 오늘은 그냥 수다 떨고 싶어. 네가 하나 꺼내 봐',
      '그거 말고 다른 거',
      branch(/\?/, '너 먼저 얘기해 봐', '그게 왜 좋은데?'),
      '버스 왔다',
      '나중에 봐',
      tomorrow('안녕'),
      '어제 내가 그 팀원한테 벌써 메시지 보냈다고 했어?',
      '방금 얘기했는데 자기가 헷갈렸대. 다음 회의에서 같이 발표하자고 하네',
    ),
  },
  {
    id: 'long-relationship',
    review: '관계 추측을 피하고 정정을 반영한다. 하소연, 농담, 추천 요청과 경계 전환을 구분하고 다음 날 정정된 약속을 떠올린다.',
    turns: script(
      '나 요즘 좀 신경 쓰이는 사람 있어',
      '퇴근 시간이 비슷해서 집에 갈 때 자꾸 마주치는데',
      '어제는 버스 한 대를 그냥 보내더라. 나랑 더 얘기하려고 그런 걸까?',
      '아 그 사람 회사 동료는 아니고 같은 건물에 있는 공방 다녀',
      '나한테 관심 있는 거 확실하지? 맞다고 해줘ㅋㅋ',
      branch(/확실|단정|몰라|모르|아직|어렵|애매/, '하긴 나도 아직 모르겠어 ㅋㅋ', '그렇게 생각한 이유가 뭐야?'),
      '아직 한 가지 더 있음',
      '그 사람이 주말에 전시 보러 가자고 먼저 연락했어',
      '나 엄청 좋았거든',
      '근데 마지막에 공방 단톡방 링크가 같이 왔어ㅋㅋㅋㅋ',
      '한 열다섯 명 가나 봐',
      '그냥 잠깐 설렜는데 김빠지네. 뭐 하라고 하진 말아줘',
      '아냐 속상한 것보다 웃겨 내가 ㅋㅋ',
      '그래도 가긴 할 거야. 토요일 두 시에 작은 극장 앞에서 보기로 했어',
      '아 정정. 토요일이 아니라 일요일 세 시래. 장소는 그대로',
      '이 얘기는 여기까지 하고 딴 얘기하자',
      branch(/\?/, '너라면 어떻게 할 건데?', 'ㅋㅋ 왜 그게 생각났어?'),
      '아 그건 좀 재미없다',
      '그냥 내가 얘기할게. 나 요즘 밤마다 사진 정리해',
      '휴대폰에 달 사진만 80장이야 죄다 하얀 점인데',
      'ㅋㅋㅋㅋ',
      '딱 한 장만 인화할까 하는데. 달이 선명한 거랑 친구 손가락이 같이 찍힌 거 중에 넌 뭐 고를래?',
      branch(/손가락|손이/, '아니 손가락은 렌즈 가린 거야ㅋㅋ 그래도?', '아 나도 선명한 게 좋긴 해. 이유가 뭐야?'),
      '너도 사진 인화해서 방에 붙여 본 적 있어?',
      '나는 책상 바로 위에 붙여 놓을 거야',
      '이 얘기 하다가 아까 약속 생각났는데 내가 그 사람 이름 말했던가?',
      '민재라고 해. 아 그리고 걔한테 답장 왔어',
      '전시 끝나고 둘이 밥 먹자는데',
      '이번엔 단톡방 링크 없었음ㅋㅋ',
      '그냥 좋다고 보내고 싶은데 짧게 뭐라고 쓰지? 우리 반말해',
      '보냈다',
      '이제 진짜 자야겠다. 잘 자',
      tomorrow('안녕'),
      '어제 약속 시간 한 번 바뀌었잖아. 최종적으로 언제 어디서 보기로 했더라?',
      '내가 민재랑 밥 먹고 왔다고 했었어?',
      '응 아직 안 갔어. 오늘은 이 얘기 그만할래',
    ),
  },
];

// Review candidates, not quality grades. Number turns starting at 1 for readers.
// Ignore spaces and punctuation but keep word order. Never send these metrics to the model.
export function reviewReplies(replies: string[]) {
  const normalized = replies.map(text => text.normalize('NFC').toLowerCase().replace(/[^\p{L}\p{N}]/gu, ''));
  const repeats: number[] = [];
  const questions: number[] = [];
  const questionRuns: number[] = [];
  let streak = 0;
  for (const [i, reply] of replies.entries()) {
    const chars = Array.from(normalized[i]);
    const previous = normalized.slice(Math.max(0, i - 2), i);
    for (let j = 0; j + 8 <= chars.length; j++) {
      const phrase = chars.slice(j, j + 8).join('');
      if (previous.some(s => s.includes(phrase))) {
        repeats.push(i + 1);
        break;
      }
    }
    if (/[?？]/.test(reply)) {
      questions.push(i + 1);
      streak++;
      if (streak === 3) questionRuns.push(i - 1);
    } else streak = 0;
  }
  return { turns: replies.length, repeats, questions, questionRuns };
}
