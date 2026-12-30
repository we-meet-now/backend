-- 비밀번호 찾기(AU-05): 비밀번호를 바꾼 시각. 이보다 먼저 발급된 회원 토큰은 거부한다(전체 기기 로그아웃).
-- 기존 행은 NULL로 남으며(= 제한 없음) 데이터는 바뀌지 않는다.
BEGIN;

ALTER TABLE "user"
    ADD COLUMN IF NOT EXISTS password_changed_at TIMESTAMP(6) WITH TIME ZONE;

COMMIT;
