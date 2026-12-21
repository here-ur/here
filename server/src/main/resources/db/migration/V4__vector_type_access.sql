-- 대화 요약 작업(서버 스케줄러)용: 앱 계정이 기억의 검색용 숫자(conversation_memories.embedding)를
-- 저장할 때 pgvector 형식(extensions.vector)으로 바꿀 수 있게 한다.
grant usage on schema extensions to here_api;
