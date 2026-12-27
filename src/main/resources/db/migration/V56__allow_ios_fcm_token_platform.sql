-- V56__allow_ios_fcm_token_platform.sql

-- 웹은 푸시를 지원하지 않으므로 발송에 쓰이지 않던 WEB 토큰을 삭제한다
DELETE FROM fcm_token WHERE platform = 'WEB';

-- 허용 값을 바꾸기 위해 기존 platform 제약을 제거한다
ALTER TABLE fcm_token DROP CONSTRAINT ck_fcm_token_platform;

-- 푸시를 지원하는 ANDROID, IOS만 허용한다. platform 도입 전에 등록된 토큰은 NULL로 남아 있다
ALTER TABLE fcm_token ADD CONSTRAINT ck_fcm_token_platform CHECK (
    platform IS NULL OR platform IN ('ANDROID', 'IOS')
);
