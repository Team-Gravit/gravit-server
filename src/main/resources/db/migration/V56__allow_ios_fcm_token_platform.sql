-- V56__allow_ios_fcm_token_platform.sql

-- iOS 푸시 지원을 위해 platform 허용 값에 IOS를 추가한다
ALTER TABLE fcm_token DROP CONSTRAINT ck_fcm_token_platform;

-- 웹은 푸시 미지원이라 토큰 등록만 허용하고 발송 대상에서는 제외한다
ALTER TABLE fcm_token ADD CONSTRAINT ck_fcm_token_platform CHECK (
    platform IS NULL OR platform IN ('ANDROID', 'IOS', 'WEB')
);
