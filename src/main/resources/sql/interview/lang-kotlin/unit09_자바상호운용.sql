-- Unit: 자바 상호운용 (Unit ID: 204)
-- Chapter: Kotlin (Chapter ID: 19)
-- Topic: KOTLIN
-- Source: gravit-interview-contents-generator/output/2026-09-24/lang-kotlin-unit09 (note_commit 4d6a66c)
-- Updated: gravit-interview-contents-generator/output/2026-11-12-rework/lang-kotlin-unit09 (note_commit 4d6a66c) ids output/2026-11-12-rework/applied-2026-12-02/ids/204/question-ids.json 1016, 1018

-- 면접 질문 생성
INSERT INTO interview_question (id, topic, unit_id, difficulty, is_active, content, model_answer, audio_key)
VALUES
(1016, 'KOTLIN', 204, 'HARD', true,
 '자바 팀이 쓰는 Kotlin 라이브러리에 기본 인자가 있는 함수를 공개했다면, 자바에서 호출할 때 어떤 문제가 생기고 어떻게 개선하나요?',
 '기본 인자는 자바에는 없는 개념이라 자바 관점에서는 어색한 형태로 노출됩니다. 기본 인자가 있는 함수는 자바에 전체 인자를 넘기는 오버로드 하나만 보이므로, 자바 호출자는 기본값이 있는 인자까지 모두 넘겨야 합니다. 이를 개선하려면 함수에 @JvmOverloads를 붙입니다. @JvmOverloads는 기본 인자마다 자바용 오버로드를 생성하므로, 자바에서도 인자를 생략한 여러 형태로 호출할 수 있습니다. 그래서 자바 코드에서 쓰일 공개 API라면 @JvmOverloads를 기본으로 고려합니다.',
 'interview-question/1016.mp3'),
(1017, 'KOTLIN', 204, 'NORMAL', true,
 '자바 SAM 인터페이스, Kotlin 일반 인터페이스, Kotlin fun interface는 Kotlin에서 람다를 전달할 때 어떤 차이가 있나요?',
 'SAM은 추상 메서드가 하나뿐인 인터페이스를 말합니다. Runnable이나 Comparator 같은 자바 SAM 인터페이스를 받는 자리에는 Kotlin 람다를 직접 넘기면 자동으로 변환되고, 변수에 담을 때처럼 대상 타입을 명시하려면 Runnable { } 같은 SAM 생성자를 씁니다. 반면 Kotlin에서 선언한 일반 인터페이스는 추상 메서드가 하나여도 SAM 변환이 적용되지 않습니다. Kotlin에는 (A) -> B 같은 함수 타입이 있으므로 굳이 인터페이스로 만들 이유가 없다는 설계 판단 때문입니다. 그래서 일반 인터페이스는 Kotlin에서 람다를 넘길 수 없고 object 표현식으로 구현해야 합니다. 람다로 받고 싶은 Kotlin 인터페이스는 fun interface로 선언하면 Validator { it.isNotBlank() }처럼 람다로 생성할 수 있고, 자바에서도 함수형 인터페이스로 사용할 수 있어 양쪽에서 가장 매끄럽습니다.',
 'interview-question/1017.mp3'),
(1018, 'KOTLIN', 204, 'NORMAL', true,
 '자바 메서드의 반환값을 Kotlin에서 받을 때, 널 어노테이션이 있을 때와 없을 때 타입이 어떻게 달라지나요?',
 '자바 코드에 널 어노테이션이 없으면 Kotlin은 그 반환 타입을 플랫폼 타입 T!으로 받아들입니다. 반대로 널 어노테이션이 있고 Kotlin이 이를 인식하면 플랫폼 타입 대신 일반 널 가능 타입이나 널 불가 타입으로 읽어 컴파일 시점 검사를 적용합니다. 예를 들어 JSpecify로 @Nullable이 붙은 반환값은 널 가능 타입으로 읽혀, Kotlin 2.1 이상에서는 널 불가 타입 변수에 대입하면 컴파일 에러가 나고, 안전 호출이 필요합니다. 처리 강도는 어노테이션 계열마다 다른데, JSR-305는 기본적으로 경고만 내고, JSpecify는 Kotlin 2.1부터 strict 모드가 기본이라 위반 시 컴파일 에러가 납니다.',
 'interview-question/1018.mp3'),
(1019, 'KOTLIN', 204, 'EASY', true,
 '자바 클래스의 getter/setter와 배열 타입은 Kotlin에서 호출할 때 어떤 형태로 보이나요?',
 '자바의 getName()/setName() 같은 getter/setter 쌍은 Kotlin에서 name 프로퍼티로 접근됩니다. 그래서 p.name = "kim"이라고 쓰면 setName("kim")이 호출됩니다. boolean isActive() 형태의 게터는 isActive 이름 그대로 프로퍼티처럼 사용합니다. 배열은 자바 int[]가 Kotlin의 IntArray로, Integer[]는 Array<Int>로 대응되므로 intArrayOf로 만든 배열을 Arrays.sort에 그대로 넘길 수 있습니다. 자바의 가변 인자 자리에 배열을 넘길 때는 스프레드 연산자 *로 배열을 펼쳐 전달합니다.',
 'interview-question/1019.mp3'),
(1020, 'KOTLIN', 204, 'EASY', true,
 'Kotlin 파일에 선언한 최상위 함수는 자바에서 어떻게 호출되며, Kotlin 함수가 던지는 IOException을 자바에서 catch하려면 무엇이 필요한가요?',
 'Utils.kt 같은 파일에 선언한 최상위 함수는 자바에서 파일명 뒤에 Kt가 붙은 UtilsKt 클래스의 static 메서드로 보이므로 UtilsKt.fn()처럼 호출합니다. 파일 상단에 @file:JvmName("StringUtils")처럼 지정하면 자바에서 보이는 클래스 이름을 바꿔 StringUtils.capitalizeFirst("a")처럼 호출할 수 있습니다. 예외를 던지는 Kotlin 함수는 자바에서 볼 때 throws 선언이 없는 형태로 보이고, 그래서 자바에서 그 예외를 catch하면 컴파일 에러가 납니다. Kotlin은 검사 예외를 강제하지 않으므로, 자바에서 IOException을 catch하려면 Kotlin 함수에 @Throws(IOException::class)를 붙여야 합니다.',
 'interview-question/1020.mp3');

-- 핵심 개념 생성
INSERT INTO interview_question_concept (id, question_id, name, type, display_order)
VALUES
-- 질문 1016
(5473, 1016, '기본 인자가 있는 함수는 자바에 전체 인자를 넘기는 오버로드 하나만 노출됨을 언급', 'ESSENTIAL', 1),
(5474, 1016, '@JvmOverloads가 기본 인자마다 자바용 오버로드를 생성함을 설명', 'ESSENTIAL', 2),
(5475, 1016, '자바 코드에서 쓰일 공개 API라면 @JvmOverloads를 기본으로 고려함을 언급', 'SUPPLEMENTARY', 3),
(5476, 1016, '기본 인자는 자바에는 없는 개념임을 언급', 'SUPPLEMENTARY', 4),

-- 질문 1017
(5480, 1017, '자바 SAM 인터페이스 자리에는 Kotlin 람다를 넘기면 자동으로 변환됨을 설명', 'ESSENTIAL', 1),
(5481, 1017, 'Kotlin 일반 인터페이스는 추상 메서드가 하나여도 SAM 변환이 적용되지 않음을 언급', 'ESSENTIAL', 2),
(5482, 1017, '람다로 받을 Kotlin 인터페이스는 fun interface로 선언해야 함을 제시', 'ESSENTIAL', 3),
(5483, 1017, 'Kotlin에는 함수 타입이 있어 일반 인터페이스에 SAM 변환을 두지 않았다는 설계 이유를 언급', 'SUPPLEMENTARY', 4),
(5484, 1017, '일반 인터페이스는 Kotlin에서 람다 대신 object 표현식으로 구현해야 함을 언급', 'SUPPLEMENTARY', 5),

-- 질문 1018
(5485, 1018, '널 어노테이션이 없는 자바 타입은 플랫폼 타입 T!로 들어옴을 언급', 'ESSENTIAL', 1),
(5486, 1018, '널 어노테이션이 인식되면 일반 널 가능·널 불가 타입으로 읽힘을 설명', 'ESSENTIAL', 2),
(5487, 1018, '널 어노테이션이 인식된 타입에는 컴파일 시점 검사가 적용됨을 언급', 'SUPPLEMENTARY', 3),
(5488, 1018, 'JSR-305 어노테이션은 기본적으로 경고만 발생시킴을 언급', 'SUPPLEMENTARY', 4),
(5489, 1018, 'JSpecify는 Kotlin 2.1부터 strict 모드가 기본임을 언급', 'SUPPLEMENTARY', 5),

-- 질문 1019
(5492, 1019, '자바 getName()/setName() 쌍이 Kotlin에서 name 프로퍼티로 접근됨을 설명', 'ESSENTIAL', 1),
(5493, 1019, 'int[]→IntArray, Integer[]→Array<Int> 중 최소 1개의 배열 대응을 제시', 'ESSENTIAL', 2),
(5494, 1019, 'boolean isActive() 게터는 isActive 이름 그대로 사용됨을 언급', 'SUPPLEMENTARY', 3),
(5495, 1019, '자바 가변 인자에 배열을 넘길 때 스프레드 연산자 *를 사용함을 언급', 'SUPPLEMENTARY', 4),

-- 질문 1020
(5496, 1020, '최상위 함수가 자바에서 파일명+Kt 클래스의 static 메서드로 호출됨을 설명', 'ESSENTIAL', 1),
(5497, 1020, '자바에서 예외를 catch하려면 Kotlin 함수에 @Throws(IOException::class)가 필요함을 제시', 'ESSENTIAL', 2),
(5498, 1020, '@file:JvmName으로 자바에서 보이는 클래스 이름을 지정할 수 있음을 언급', 'SUPPLEMENTARY', 3),
(5499, 1020, '@Throws가 없으면 throws 선언이 없어 자바의 catch가 컴파일 에러가 됨을 설명', 'SUPPLEMENTARY', 4);
