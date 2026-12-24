-- 캐릭터 만나기에서 정한 프로필. 예전에는 앱이 로그인 계정 정보(auth.users.raw_user_meta_data의 here_profile_v1)에 직접 저장했다.
create table public.member_profiles (
  user_id uuid primary key references public.members(user_id) on delete cascade,
  companion_name text check (char_length(companion_name) between 1 and 20), -- 비어 있으면 '처음부터 다시 만들기'로 지운 상태
  nickname text not null default '' check (char_length(nickname) <= 20),
  shape text check (char_length(shape) <= 40),
  color text check (char_length(color) <= 40),
  voice text check (char_length(voice) <= 40),
  talk_style text check (talk_style in ('listen', 'sort', 'chat')),
  accessory text check (char_length(accessory) <= 40),
  concern_code text check (char_length(concern_code) <= 40),
  support_code text check (char_length(support_code) <= 40),
  lately_answer text check (char_length(lately_answer) <= 100),
  concern_answer text check (char_length(concern_answer) <= 100),
  want_answer text check (char_length(want_answer) <= 100),
  support_answer text check (char_length(support_answer) <= 100),
  updated_at timestamptz not null default now()
);

-- 저장해 둔 프로필 옮기기. 아는 버전(1)만, 초기화한 회원은 초기화한 상태 그대로
insert into public.member_profiles (user_id, companion_name, nickname, shape, color, voice, talk_style, accessory,
  concern_code, support_code, lately_answer, concern_answer, want_answer, support_answer)
select m.user_id,
  nullif(left(btrim(saved.profile ->> 'companion'), 20), ''),
  coalesce(left(btrim(saved.profile ->> 'nickname'), 20), ''),
  left(saved.profile ->> 'shape', 40),
  left(saved.profile ->> 'color', 40),
  left(saved.profile ->> 'voice', 40),
  case when saved.profile ->> 'style' in ('listen', 'sort', 'chat') then saved.profile ->> 'style' end,
  left(saved.profile ->> 'accessory', 40),
  left(saved.profile ->> 'concern', 40),
  left(saved.profile ->> 'support', 40),
  left(saved.profile -> 'onboardingAnswers' ->> 'lately', 100),
  left(saved.profile -> 'onboardingAnswers' ->> 'concern', 100),
  left(saved.profile -> 'onboardingAnswers' ->> 'want', 100),
  left(saved.profile -> 'onboardingAnswers' ->> 'support', 100)
from public.members m
join auth.users u on u.id = m.user_id
cross join lateral (values (u.raw_user_meta_data -> 'here_profile_v1' -> 'profile')) as saved(profile)
where u.raw_user_meta_data -> 'here_profile_v1' -> 'version' = '1'::jsonb
  and (saved.profile = 'null'::jsonb or btrim(saved.profile ->> 'companion') <> '');

-- 가입할 때 카카오·구글로 확인된 계정인지 본다
grant select on auth.identities to here_api;
