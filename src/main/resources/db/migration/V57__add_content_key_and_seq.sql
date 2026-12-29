-- V57__add_content_key_and_seq.sql

-- 학습 콘텐츠를 환경(dev, 운영)과 상관없이 같은 이름으로 찾기 위한 키를 추가한다.
-- 지금은 id가 "DB 내부 번호"와 "환경 간 같은 콘텐츠의 이름"을 겸해, 외부 생성기가 id를 직접 지정해 넣고
-- IDENTITY를 수동으로 맞춰야 했다(#685).
-- 레슨, 문제: content_key (UNIQUE, 한 번 정하면 바꾸지 않음. 형식 {과목}-u{유닛}-{l|p}{번호})
-- 선지, 주관식 정답: 문제 안 순번 seq (UNIQUE(problem_id, seq). 만든 순서이며 화면 순서가 아님)
-- id와 외래키, API는 그대로 둔다.

-- 1) 컬럼 추가 (백필 전이라 NULL 허용)
ALTER TABLE lesson
    ADD COLUMN IF NOT EXISTS content_key VARCHAR(64);
ALTER TABLE problem
    ADD COLUMN IF NOT EXISTS content_key VARCHAR(64);
ALTER TABLE "option"
    ADD COLUMN IF NOT EXISTS seq SMALLINT;
ALTER TABLE answer
    ADD COLUMN IF NOT EXISTS seq SMALLINT;

-- 2) 레슨 키 백필: 유닛의 노트 경로(예: network/unit05)에서 과목과 유닛 번호를, 번호는 현재 id를 쓴다.
-- dev와 운영의 기존 id가 같으므로 두 DB에 같은 키가 생긴다. 노트 경로가 없는 유닛의 레슨은 auto 키를 쓴다.
UPDATE lesson l
SET content_key = CASE
                      WHEN u.note_path IS NOT NULL
                          THEN split_part(u.note_path, '/', 1) || '-u'
                                   || replace(split_part(u.note_path, '/', 2), 'unit', '') || '-l' || l.id
                      ELSE 'auto-l' || l.id
    END
FROM unit u
WHERE u.id = l.unit_id
  AND l.content_key IS NULL;

-- 유닛을 찾지 못한 레슨이 있으면 auto 키로 채운다
UPDATE lesson
SET content_key = 'auto-l' || id
WHERE content_key IS NULL;

-- 3) 문제 키 백필: 레슨이 속한 유닛 기준으로 같은 규칙을 쓴다.
UPDATE problem p
SET content_key = CASE
                      WHEN u.note_path IS NOT NULL
                          THEN split_part(u.note_path, '/', 1) || '-u'
                                   || replace(split_part(u.note_path, '/', 2), 'unit', '') || '-p' || p.id
                      ELSE 'auto-p' || p.id
    END
FROM lesson l
         JOIN unit u ON u.id = l.unit_id
WHERE l.id = p.lesson_id
  AND p.content_key IS NULL;

UPDATE problem
SET content_key = 'auto-p' || id
WHERE content_key IS NULL;

-- 4) 선지, 정답 순번 백필: 문제마다 id 순으로 1부터 매긴다.
UPDATE "option" o
SET seq = s.rn
FROM (SELECT id, ROW_NUMBER() OVER (PARTITION BY problem_id ORDER BY id) AS rn
      FROM "option") s
WHERE s.id = o.id
  AND o.seq IS NULL;

UPDATE answer a
SET seq = s.rn
FROM (SELECT id, ROW_NUMBER() OVER (PARTITION BY problem_id ORDER BY id) AS rn
      FROM answer) s
WHERE s.id = a.id
  AND a.seq IS NULL;

-- 5) 키나 순번 없이 들어오는 INSERT(기존 id 지정 SQL, 서버의 staging 반영)는 트리거가 채운다.
-- 레슨, 문제는 'auto-{l|p}{id}'를 쓴다. 외부 생성기의 키({과목}-…)와 겹치지 않게 접두어를 나눈다.
-- 선지, 정답은 같은 문제의 다음 순번을 쓴다.
CREATE OR REPLACE FUNCTION fill_lesson_content_key() RETURNS trigger AS
$$
BEGIN
    IF NEW.content_key IS NULL THEN
        NEW.content_key := 'auto-l' || NEW.id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION fill_problem_content_key() RETURNS trigger AS
$$
BEGIN
    IF NEW.content_key IS NULL THEN
        NEW.content_key := 'auto-p' || NEW.id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION fill_option_seq() RETURNS trigger AS
$$
BEGIN
    IF NEW.seq IS NULL THEN
        SELECT COALESCE(MAX(seq), 0) + 1 INTO NEW.seq FROM "option" WHERE problem_id = NEW.problem_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION fill_answer_seq() RETURNS trigger AS
$$
BEGIN
    IF NEW.seq IS NULL THEN
        SELECT COALESCE(MAX(seq), 0) + 1 INTO NEW.seq FROM answer WHERE problem_id = NEW.problem_id;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS tr_lesson_content_key ON lesson;
CREATE TRIGGER tr_lesson_content_key
    BEFORE INSERT ON lesson
    FOR EACH ROW EXECUTE FUNCTION fill_lesson_content_key();

DROP TRIGGER IF EXISTS tr_problem_content_key ON problem;
CREATE TRIGGER tr_problem_content_key
    BEFORE INSERT ON problem
    FOR EACH ROW EXECUTE FUNCTION fill_problem_content_key();

DROP TRIGGER IF EXISTS tr_option_seq ON "option";
CREATE TRIGGER tr_option_seq
    BEFORE INSERT ON "option"
    FOR EACH ROW EXECUTE FUNCTION fill_option_seq();

DROP TRIGGER IF EXISTS tr_answer_seq ON answer;
CREATE TRIGGER tr_answer_seq
    BEFORE INSERT ON answer
    FOR EACH ROW EXECUTE FUNCTION fill_answer_seq();

-- 6) 제약: 백필이 끝났으므로 NOT NULL과 UNIQUE를 건다.
ALTER TABLE lesson
    ALTER COLUMN content_key SET NOT NULL;
ALTER TABLE problem
    ALTER COLUMN content_key SET NOT NULL;
ALTER TABLE "option"
    ALTER COLUMN seq SET NOT NULL;
ALTER TABLE answer
    ALTER COLUMN seq SET NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS ux_lesson_content_key ON lesson (content_key);
CREATE UNIQUE INDEX IF NOT EXISTS ux_problem_content_key ON problem (content_key);
CREATE UNIQUE INDEX IF NOT EXISTS ux_option_problem_seq ON "option" (problem_id, seq);
CREATE UNIQUE INDEX IF NOT EXISTS ux_answer_problem_seq ON answer (problem_id, seq);

-- 7) staging 테이블: staging에 키, 순번을 같이 넣으면 반영(promote) 때 본 테이블로 그대로 복사한다.
-- 비어 있으면 본 테이블 트리거가 채운다. staging은 임시 적재라 제약을 걸지 않는다.
ALTER TABLE lesson_staging
    ADD COLUMN IF NOT EXISTS content_key VARCHAR(64);
ALTER TABLE problem_staging
    ADD COLUMN IF NOT EXISTS content_key VARCHAR(64);
ALTER TABLE option_staging
    ADD COLUMN IF NOT EXISTS seq SMALLINT;
ALTER TABLE answer_staging
    ADD COLUMN IF NOT EXISTS seq SMALLINT;
