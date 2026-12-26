-- V55__add_grading_model_to_interview_feedback.sql

-- 문항을 채점한 응답 모델명. 1순위가 답하면 요청 별칭, fallback이면 실제 모델명. 무응답 문항과 기존 행은 NULL
ALTER TABLE interview_feedback ADD COLUMN grading_model VARCHAR(100);
