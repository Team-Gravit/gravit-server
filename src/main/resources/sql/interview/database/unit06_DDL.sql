-- Unit: DDL (Unit ID: 47)
-- Chapter: 데이터베이스 (Chapter ID: 4)
-- Topic: DATABASE
-- Source: gravit-interview-contents-generator/output/2026-09-23/cs-database-unit06 (note_commit 4d6a66c)
-- Updated: gravit-interview-contents-generator/output/2026-11-12-rework/cs-database-unit06 (note_commit 4d6a66c) ids output/2026-11-12-rework/applied-2026-12-02/ids/47/question-ids.json 231, 232, 233

-- 면접 질문 생성
INSERT INTO interview_question (id, topic, unit_id, difficulty, is_active, content, model_answer, audio_key)
VALUES
(231, 'DATABASE', 47, 'HARD', true,
 '데이터가 쌓인 운영 테이블에 중복을 막는 제약 조건을 추가해야 합니다. 어떤 DDL 명령어로 처리하고, 왜 그 명령어를 고르나요?',
 'ALTER로 처리합니다. ALTER는 테이블의 구조를 수정하는 명령어이고, ALTER TABLE에 ADD CONSTRAINT를 붙여 이미 있는 테이블에 UNIQUE 제약 조건을 추가할 수 있습니다. 다른 방법으로 DROP으로 테이블을 삭제한 뒤 CREATE로 다시 만들 수도 있지만, DROP은 테이블 같은 데이터베이스 객체를 삭제하는 명령어여서 테이블을 삭제하면 그 테이블에 쌓여 있던 데이터도 함께 삭제됩니다. 그래서 데이터가 쌓인 운영 테이블에는 ALTER로 제약 조건만 추가하는 쪽을 고릅니다.',
 'interview-question/231.mp3'),
(232, 'DATABASE', 47, 'NORMAL', true,
 'ALTER와 TRUNCATE는 둘 다 이미 있는 테이블에 실행하는데, 각각 테이블의 무엇을 바꾸나요?',
 'ALTER는 테이블의 구조를 수정하는 명령어입니다. 컬럼을 추가·수정·삭제하거나 컬럼명을 수정하고, 제약 조건을 추가하거나 삭제하는 식으로 테이블의 구조를 바꿉니다. 반면 TRUNCATE는 테이블의 모든 데이터를 삭제하고 초기 상태로 되돌리는 명령어입니다. 즉 ALTER는 테이블의 구조를 바꾸고, TRUNCATE는 테이블의 데이터를 비운다는 점이 다릅니다.',
 'interview-question/232.mp3'),
(233, 'DATABASE', 47, 'NORMAL', true,
 '테이블에 DROP을 실행할 때와 TRUNCATE를 실행할 때 결과는 어떻게 다른가요?',
 'DROP은 데이터베이스나 테이블 같은 데이터베이스 객체를 삭제하는 명령어여서, 테이블에 실행하면 테이블이라는 객체 자체가 삭제됩니다. 반면 TRUNCATE는 테이블의 모든 데이터를 삭제하고 테이블을 초기 상태로 되돌리는 명령어입니다. 즉 DROP은 테이블 객체를 없애고, TRUNCATE는 테이블의 데이터를 비워 초기 상태로 만든다는 점이 다릅니다. DROP은 DROP DATABASE처럼 데이터베이스를 삭제할 때도 쓰고, DROP TABLE IF EXISTS처럼 존재 여부를 확인한 뒤 삭제할 수도 있습니다.',
 'interview-question/233.mp3'),
(234, 'DATABASE', 47, 'EASY', true,
 'DDL이 무엇인지와 DDL에 속하는 대표적인 명령어들이 각각 어떤 기능을 하는지 설명해 주세요.',
 'DDL은 Data Definition Language의 약자로, 데이터베이스의 구조를 정의하는 언어입니다. 테이블, 인덱스, 스키마 같은 데이터베이스 객체를 생성하고 수정하고 삭제하는 역할을 합니다. 대표적인 명령어로는 CREATE, ALTER, DROP, TRUNCATE가 있습니다. CREATE는 데이터베이스나 테이블 등 객체를 생성하는 명령어이고, ALTER는 테이블 구조를 수정하는 명령어입니다. DROP은 데이터베이스나 테이블 등 객체를 삭제하고, TRUNCATE는 테이블 데이터를 전체 초기화해 초기 상태로 되돌립니다. 예를 들어 CREATE TABLE students (...) 로 테이블을 만들고, ALTER TABLE students ADD phone VARCHAR(20); 으로 컬럼을 추가하며, DROP TABLE students 로 테이블을 지우고, TRUNCATE TABLE students; 로 데이터만 비웁니다.',
 'interview-question/234.mp3'),
(235, 'DATABASE', 47, 'EASY', true,
 'CREATE 명령어는 어떤 역할을 하며, CREATE TABLE로 테이블을 만들 때 컬럼에 지정할 수 있는 제약 조건에는 어떤 것들이 있는지 설명해 주세요.',
 'CREATE는 데이터베이스나 테이블 같은 데이터베이스 객체를 생성하는 명령어입니다. CREATE DATABASE school; 처럼 데이터베이스를 만들 수도 있고, CREATE TABLE students (...); 처럼 테이블을 만들 수도 있습니다. 테이블을 생성할 때 컬럼에는 여러 제약 조건을 지정할 수 있는데, student_id INT PRIMARY KEY처럼 기본 키를 지정하거나, name VARCHAR(50) NOT NULL처럼 값이 비어 있으면 안 되게 하거나, email VARCHAR(100) UNIQUE처럼 중복을 허용하지 않도록 할 수 있습니다. 또 department_id에 대해 FOREIGN KEY (department_id) REFERENCES departments(department_id)처럼 다른 테이블을 참조하는 외래 키를 지정할 수 있고, created_at DATE DEFAULT CURRENT_DATE처럼 기본값을 지정할 수도 있습니다.',
 'interview-question/235.mp3');

-- 핵심 개념 생성
INSERT INTO interview_question_concept (id, question_id, name, type, display_order)
VALUES
-- 질문 231
(1184, 231, '기존 테이블에 제약 조건을 추가할 때 ALTER를 쓴다고 제시', 'ESSENTIAL', 1),
(1185, 231, 'DROP으로 테이블을 삭제하면 쌓여 있던 데이터도 함께 삭제된다고 설명', 'ESSENTIAL', 2),
(1186, 231, 'ADD CONSTRAINT로 UNIQUE 제약 조건을 추가하는 형태를 언급', 'SUPPLEMENTARY', 3),

-- 질문 232
(1189, 232, 'ALTER는 테이블의 구조를 수정한다고 설명', 'ESSENTIAL', 1),
(1190, 232, 'TRUNCATE는 테이블의 모든 데이터를 삭제한다고 설명', 'ESSENTIAL', 2),
(1191, 232, '컬럼 추가·컬럼 수정·컬럼 삭제·컬럼명 수정·제약 조건 추가·제약 조건 삭제 중 최소 1개를 ALTER의 작업으로 제시', 'SUPPLEMENTARY', 3),

-- 질문 233
(1195, 233, 'DROP은 테이블이라는 데이터베이스 객체 자체를 삭제한다고 설명', 'ESSENTIAL', 1),
(1196, 233, '모든 데이터 삭제·초기 상태로 되돌림 중 최소 1개를 TRUNCATE의 결과로 설명', 'ESSENTIAL', 2),
(1197, 233, 'DROP DATABASE로 데이터베이스도 삭제할 수 있음을 언급', 'SUPPLEMENTARY', 3),
(1198, 233, 'DROP TABLE IF EXISTS로 존재 여부를 확인한 뒤 삭제할 수 있음을 언급', 'SUPPLEMENTARY', 4),

-- 질문 234
(1199, 234, 'DDL이 데이터베이스의 구조를 정의하는 언어임을 설명', 'ESSENTIAL', 1),
(1200, 234, '테이블·인덱스·스키마 중 최소 2개를 DDL이 다루는 데이터베이스 객체로 제시', 'ESSENTIAL', 2),
(1201, 234, 'CREATE·ALTER·DROP·TRUNCATE 중 최소 3개를 DDL 명령어로 제시', 'ESSENTIAL', 3),
(1202, 234, 'CREATE는 객체 생성, ALTER는 테이블 구조 수정처럼 명령어별 기능을 최소 2개 서술', 'ESSENTIAL', 4),
(1203, 234, 'DDL의 약자가 Data Definition Language임을 언급', 'SUPPLEMENTARY', 5),

-- 질문 235
(1204, 235, 'CREATE가 데이터베이스나 테이블 등 객체를 생성하는 명령어임을 설명', 'ESSENTIAL', 1),
(1205, 235, 'PRIMARY KEY·NOT NULL·UNIQUE·FOREIGN KEY 중 최소 3개를 컬럼 제약 조건으로 제시', 'ESSENTIAL', 2),
(1206, 235, 'FOREIGN KEY가 REFERENCES로 다른 테이블을 참조하도록 지정함을 명시', 'SUPPLEMENTARY', 3),
(1207, 235, 'DEFAULT CURRENT_DATE처럼 컬럼 기본값을 지정할 수 있음을 언급', 'SUPPLEMENTARY', 4),
(1208, 235, 'CREATE DATABASE school처럼 데이터베이스도 생성할 수 있음을 언급', 'SUPPLEMENTARY', 5);
