<!-- BEGIN:nextjs-agent-rules -->

## This is NOT the Next.js you know

This version has breaking changes — APIs, conventions, and file structure may all differ from your training data. Read the relevant guide in `node_modules/next/dist/docs/` (resolved from this file's directory; in monorepos the `next` package may not be visible from the repo root) before writing any code. Heed deprecation notices.

This block is written and re-added by `next dev` — verify at `node_modules/next/dist/server/lib/generate-agent-files.js`. Removing it from a diff only re-creates the uncommitted change; committing it with your work keeps the tree clean.

<!-- END:nextjs-agent-rules -->

## 폴더 구조

- `src/app`: 경로 파일만 둔다 (`page.tsx`, `layout.tsx`, `api/*/route.ts`, `auth/callback`, `dev/*`). 공통 UI는 `src/app/ui`, 아이콘은 `src/app/art.tsx`, 전역 스타일(`globals.css`, `app-frame.css`, `seed-foundation.css` 등 `layout.tsx`가 불러오는 CSS)도 여기 둔다.
- `src/features/<기능>`: 기능별 화면 부품·훅·로직. `voice`(음성) · `chat`(글 대화·위기 감지) · `memory`(기억·대화 저장·맥락) · `report`(리포트) · `onboarding`(캐릭터 만나기) · `auth`(로그인·회원·탈퇴) · `cat`(고양이·정원·꾸미기·효과음) · `home`(홈·메뉴·설정) · `help`(도움받기·친구). 새 기능 코드는 해당 폴더에 만들고, 기능 폴더 안에 하위 폴더는 만들지 않는다.
- `src/lib`: 여러 기능이 같이 쓰는 공통 기반만 둔다 (supabase, 암호화, 에러 기록, 요청 처리, 이용량, 분석 등). 화면 파일과 이름이 대소문자만 다른 로직(`report.ts`·`log.ts`·`onboarding.ts`·`garden.ts`·`friends.ts`·`practice.ts`)도 여기 둔다. 같은 폴더에 `report.ts`와 `Report.tsx`가 함께 있으면 Mac과 Linux에서 import가 다르게 풀린다.
- 테스트(`*.test.ts`)는 대상 파일 옆에 둔다. 여러 기능에 걸친 DB·흐름 테스트(`*-db.test.ts` 등)는 `src/lib`에 둔다.
- 경로 파일(page·layout·route)과 `public/`은 옮기지 않는다. 옮기면 URL이 바뀐다.
- `server/`: Spring 백엔드. Next API를 하나씩 옮겨 오는 중이며 규칙은 [server/CLAUDE.md](server/CLAUDE.md)를 따른다.

## Here UI

- 새 화면과 기존 화면의 공통 UI에는 **Framework7 React의 iOS 테마**를 기본으로 사용한다. 먼저 `src/app/ui/`의 공통 컴포넌트를 확인하고, 새 공통 요소는 그 폴더에 추가한다.
- `src/app/layout.tsx`에서 `ui/FrameworkShell.tsx`와 `ui/framework7.css`를 연결한다. `FrameworkShell`은 `theme="ios"`를 사용한다. Framework7 패키지 CSS는 전용 파일에서 `framework7` 레이어로 불러오고, Here 테마 조정은 `ui/foundation.css`에서 `--f7-*` 변수로 관리한다.
- 공통 UI 아이콘은 24×24px 그리드와 KRDS 키라인(정사각 18×18, 원형 20×20, 가로 20×16, 세로 16×20)을 기준으로 정렬한다. 기본 스트로크는 24px에서 1.5px이며 내부 도형을 줄여도 이 두께를 유지한다. `npm run icons:build`로 키라인을 생성·검증한다. **Iconsax Free**만 사용하고 `src/app/art.tsx`의 `Icon`으로 렌더링한다. 무료 원본은 `public/icons/iconsax-free.svg`, 출처와 매핑은 같은 폴더의 `NOTICE.md`에 둔다. 스피커는 `volume-high / Twotone`, 음소거는 `volume-slash / Twotone`을 쓴다. 아이콘만 있는 버튼에는 동작을 설명하는 접근성 이름을 붙인다. 피그마에서 지정한 장식 에셋과 브랜드 로고는 해당 원본을 유지한다.
- 컴포넌트를 교체할 때 폼 제출, 키보드 입력, 포커스 복귀를 보존한다. Framework7 React가 필요한 DOM 속성이나 이벤트를 전달하지 않으면 네이티브 요소에 Framework7 클래스를 적용한다.
- UI 수정 후 로컬 브라우저에서 변경한 화면을 조작해 본다. 테마 로딩을 수정했다면 홈에서 반투명 글 대화 버튼과 검정 마이크 버튼을 확인하고 `npm run build`로 검증한다. `ios` 클래스 확인에 더해 실제 스타일이나 `--f7-glass-bg-color` 계산값을 확인한다.
- Tailwind 기본 스타일(base 레이어)이 Framework7 레이어보다 뒤라서, Framework7 컴포넌트의 여백·둥근 모서리·테두리가 지워질 수 있다. 목록(List) 여백은 `ui/framework7.css`의 `framework7-restore` 레이어에서 다시 적용하며, 다른 컴포넌트에서 같은 문제가 보이면 그곳에 더한다. `List` 안에 `ListItem`을 감싼 컴포넌트를 넣을 때는 `<ul>`을 직접 둔다(바로 아래 자식이 `ListItem`일 때만 자동으로 감싼다).
