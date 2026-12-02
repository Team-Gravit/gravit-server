-- Unit: 서브쿼리 (Unit ID: 49)
-- Chapter: 데이터베이스 (Chapter ID: 4)
-- Topic: DATABASE
-- Source: gravit-interview-contents-generator/output/2026-09-23/cs-database-unit08 (note_commit 4d6a66c)
-- Updated: gravit-interview-contents-generator/output/2026-11-12-rework/cs-database-unit08 (note_commit 4d6a66c) ids output/2026-11-12-rework/applied-2026-12-02/ids/49/question-ids.json 241

-- 면접 질문 생성
INSERT INTO interview_question (id, topic, unit_id, difficulty, is_active, content, model_answer, audio_key)
VALUES
(241, 'DATABASE', 49, 'HARD', true,
 '한 부서 직원들의 이름을 돌려주는 서브쿼리를 등호로 비교했더니 오류가 났습니다. 원인은 무엇이고 어떻게 해결하나요?',
 '서브쿼리는 결과로 반환하는 행의 개수에 따라 단일행 서브쿼리와 다중행 서브쿼리로 나뉩니다. 등호를 비롯한 비교 연산자는 서브쿼리의 결과가 단 하나의 행만 반환되는 단일행 서브쿼리에서 사용하는 연산자입니다. 그런데 한 부서 직원들의 이름을 돌려주는 서브쿼리는 결과가 여러 개의 행을 반환하는 경우이므로 다중행 서브쿼리입니다. 다중행 서브쿼리를 단일행 서브쿼리용 비교 연산자로 비교한 것이 원인입니다. 해결하려면 등호 대신 IN, ANY, ALL, EXISTS 같은 다중행 연산자를 사용합니다. 예를 들어 IN 연산자는 서브쿼리 결과 중 하나라도 일치하면 참이 되므로, 이름이 그 결과 중 하나와 같은 행을 찾을 수 있습니다. 참고로 실행 순서는 서브쿼리가 먼저 실행되고 그다음 메인쿼리가 실행됩니다.',
 'interview-question/241.mp3'),
(242, 'DATABASE', 49, 'NORMAL', true,
 'FROM 절에 사용하는 인라인 뷰와 SELECT 절에 사용하는 스칼라 서브쿼리는 각각 어떻게 쓰이고 어떤 제약이 있는지 차이를 설명해 주세요.',
 '둘은 서브쿼리가 놓이는 위치가 다릅니다. 인라인 뷰는 FROM 절에 사용되는 서브쿼리로, 그 결과를 하나의 테이블처럼 사용합니다. 대신 반드시 별칭(alias)을 지정해야 한다는 제약이 있어서, 예를 들어 FROM (SELECT * FROM employee WHERE office_worker = ''사원'') EX1 처럼 EX1 같은 별칭을 붙여야 합니다. 스칼라 서브쿼리는 SELECT 절에 사용되는 서브쿼리로, 결과를 하나의 컬럼처럼 사용합니다. 제약은 하나의 레코드만 반환할 수 있다는 점이라 두 개 이상의 레코드는 반환할 수 없고, 일치하는 데이터가 없으면 NULL을 반환합니다. 참고로 WHERE 절에 쓰여 조건 값을 서브쿼리로 지정하는 경우는 중첩 서브쿼리라고 해서 위치에 따라 셋으로 구분합니다.',
 'interview-question/242.mp3'),
(243, 'DATABASE', 49, 'NORMAL', true,
 '단일행 서브쿼리와 다중행 서브쿼리는 어떤 기준으로 나뉘며, 각각 어떤 연산자를 사용하는지 차이를 설명해 주세요.',
 '구분 기준은 서브쿼리가 반환하는 행의 개수입니다. 단일행 서브쿼리는 서브쿼리의 결과가 단 하나의 행만 반환되는 경우이고, 다중행 서브쿼리는 결과가 여러 개의 행을 반환하는 경우입니다. 따라서 사용할 수 있는 연산자도 달라집니다. 단일행 서브쿼리는 =, >, <, >=, <=, != 같은 연산자를 사용해서 WHERE name = (SELECT name FROM employee WHERE name = ''정대리'') 처럼 작성합니다. 다중행 서브쿼리는 IN, ANY, ALL, EXISTS 등의 연산자를 사용합니다. 예를 들어 IN은 서브쿼리 결과 중 하나라도 일치하면 참이 되고, ALL은 서브쿼리 결과의 모든 값이 조건을 만족해야 참이 됩니다.',
 'interview-question/243.mp3'),
(244, 'DATABASE', 49, 'EASY', true,
 '서브쿼리란 무엇이며, 서브쿼리를 작성할 때 지켜야 하는 조건에는 어떤 것들이 있는지 설명해 주세요.',
 '서브쿼리는 다른 쿼리 내부에 포함되어 있는 SELECT 문을 말합니다. 서브쿼리를 포함하는 쿼리를 외부쿼리 또는 메인쿼리라고 하고, 안쪽의 서브쿼리를 내부쿼리라고 합니다. 작성 조건으로는 먼저 서브쿼리는 SELECT 문으로만 작성할 수 있고, 반드시 괄호로 감싸서 표현해야 합니다. 또 괄호 끝에는 세미콜론(;)을 쓰지 않으며, 서브쿼리 안에서는 ORDER BY를 사용할 수 없습니다. 이렇게 서브쿼리를 쓰면 쿼리를 구조화해 각 부분을 명확히 구분할 수 있고 가독성이 좋아지며, 복잡한 JOIN이나 UNION을 대체하는 방법도 됩니다.',
 'interview-question/244.mp3'),
(245, 'DATABASE', 49, 'EASY', true,
 'SELECT 문 외에 INSERT, UPDATE, DELETE 같은 DML 문에서도 서브쿼리를 활용할 수 있는데, 각 문장에서 서브쿼리가 어떤 역할을 하는지 설명해 주세요.',
 'INSERT 문에서는 다른 테이블의 데이터를 조회하여 그대로 삽입하는 데 서브쿼리를 씁니다. 예를 들어 INSERT INTO table1 (SELECT * FROM table2) 처럼 table2의 모든 데이터를 table1에 넣을 수 있습니다. UPDATE 문에서는 서브쿼리로 조건을 지정해 데이터를 수정합니다. 인턴의 급여를 10만원 인상할 때 WHERE id = (SELECT id FROM employee WHERE office_worker = ''인턴'') 처럼 대상 행을 서브쿼리로 찾습니다. DELETE 문도 같은 방식으로 서브쿼리를 조건에 사용해 인턴 직급 데이터만 삭제할 수 있습니다. 이렇게 서브쿼리를 쓰면 쿼리를 구조화해 각 부분을 명확히 구분할 수 있어 가독성이 좋아지고, 복잡한 JOIN이나 UNION을 대체하는 또 다른 방법이 됩니다.',
 'interview-question/245.mp3');

-- 핵심 개념 생성
INSERT INTO interview_question_concept (id, question_id, name, type, display_order)
VALUES
-- 질문 241
(1233, 241, '서브쿼리 결과가 여러 개의 행이라 다중행 서브쿼리임을 설명', 'ESSENTIAL', 1),
(1234, 241, '비교 연산자는 단 하나의 행만 반환되는 단일행 서브쿼리에서 사용함을 설명', 'ESSENTIAL', 2),
(1235, 241, 'IN·ANY·ALL·EXISTS 중 최소 1개를 다중행 연산자로 제시', 'ESSENTIAL', 3),
(1236, 241, 'IN은 서브쿼리 결과 중 하나라도 일치하면 참임을 언급', 'SUPPLEMENTARY', 4),
(1237, 241, '서브쿼리가 먼저 실행된 뒤 메인쿼리가 실행되는 순서를 설명', 'SUPPLEMENTARY', 5),

-- 질문 242
(1238, 242, '인라인 뷰는 FROM 절 서브쿼리로 하나의 테이블처럼 사용됨을 설명', 'ESSENTIAL', 1),
(1239, 242, '스칼라 서브쿼리는 SELECT 절 서브쿼리로 하나의 컬럼처럼 사용됨을 서술', 'ESSENTIAL', 2),
(1240, 242, '인라인 뷰는 반드시 별칭(alias)을 지정해야 함을 언급', 'ESSENTIAL', 3),
(1241, 242, '스칼라 서브쿼리는 하나의 레코드만 반환 가능함을 명시', 'ESSENTIAL', 4),
(1242, 242, '스칼라 서브쿼리는 일치하는 데이터가 없으면 NULL을 반환함을 제시', 'SUPPLEMENTARY', 5),
(1243, 242, '중첩 서브쿼리는 WHERE 절에서 조건 값을 지정하는 서브쿼리임을 명시', 'SUPPLEMENTARY', 6),

-- 질문 243
(1244, 243, '단일행 서브쿼리는 결과가 단 하나의 행만 반환되는 경우임을 설명', 'ESSENTIAL', 1),
(1245, 243, '다중행 서브쿼리는 결과가 여러 개의 행을 반환하는 경우임을 서술', 'ESSENTIAL', 2),
(1246, 243, '단일행 서브쿼리에서 =, >, <, >=, <= 중 최소 2개를 연산자로 언급', 'ESSENTIAL', 3),
(1247, 243, '다중행 서브쿼리에서 IN·ANY·ALL·EXISTS 중 최소 2개를 연산자로 제시', 'ESSENTIAL', 4),
(1248, 243, 'ALL은 서브쿼리 결과의 모든 값이 조건을 만족해야 참임을 명시', 'SUPPLEMENTARY', 5),

-- 질문 244
(1249, 244, '서브쿼리는 다른 쿼리 내부에 포함된 SELECT 문임을 설명', 'ESSENTIAL', 1),
(1250, 244, '서브쿼리는 반드시 괄호로 감싸서 표현해야 함을 언급', 'ESSENTIAL', 2),
(1251, 244, '서브쿼리 안에서는 ORDER BY를 사용할 수 없음을 명시', 'ESSENTIAL', 3),
(1252, 244, '서브쿼리를 포함하는 쿼리를 외부쿼리, 포함된 쿼리를 내부쿼리라 구분', 'SUPPLEMENTARY', 4),
(1253, 244, '서브쿼리 괄호 끝에는 세미콜론(;)을 쓰지 않음을 제시', 'SUPPLEMENTARY', 5),

-- 질문 245
(1254, 245, 'INSERT 문에서 다른 테이블의 데이터를 조회하여 삽입할 수 있음을 설명', 'ESSENTIAL', 1),
(1255, 245, 'UPDATE 문에서 서브쿼리로 조건을 지정하여 데이터를 수정함을 언급', 'ESSENTIAL', 2),
(1256, 245, 'DELETE 문에서 서브쿼리로 조건을 지정하여 데이터를 삭제함을 서술', 'ESSENTIAL', 3),
(1257, 245, '서브쿼리가 복잡한 JOIN이나 UNION을 대체하는 방법이 됨을 제시', 'SUPPLEMENTARY', 4),
(1258, 245, '서브쿼리로 쿼리를 구조화하여 가독성이 좋아짐을 명시', 'SUPPLEMENTARY', 5);
