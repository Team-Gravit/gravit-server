package gravit.code.interviewFeedback.infrastructure;

import gravit.code.interviewFeedback.domain.InterviewStructureLevel;
import gravit.code.interviewFeedback.dto.internal.InterviewConceptJudgmentDto;
import gravit.code.interviewFeedback.dto.internal.InterviewGradingJudgmentDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

@DisplayName("InterviewGradingJudgmentParser")
class InterviewGradingJudgmentParserTest {

    private static final String CONCEPT_NAME = "피벗을 기준으로 분할";
    private static final String SUGGESTION = "**결론 먼저 말하기**";

    private final InterviewGradingJudgmentParser parser = new InterviewGradingJudgmentParser();

    private static String 응답(
            String conceptName,
            String suggestion
    ) {
        return """
                {"conceptJudgments":[{"name":"%s","evidence":"근거","covered":true}],\
                "wrongConcepts":[],"structureLevel":"CONCLUSION_FIRST","offTopic":false,\
                "irrelevantStatementCount":0,"improvementSuggestion":"%s"}"""
                .formatted(conceptName, suggestion);
    }

    @Nested
    @DisplayName("응답을 변환할 때")
    class Parse {

        @Test
        void 정상_응답을_판정으로_변환한다() {
            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(응답(CONCEPT_NAME, SUGGESTION));

            // then
            assertThat(result).hasValueSatisfying(judgment -> assertSoftly(softly -> {
                softly.assertThat(judgment.conceptJudgments()).hasSize(1);
                softly.assertThat(judgment.conceptJudgments().get(0).name()).isEqualTo(CONCEPT_NAME);
                softly.assertThat(judgment.conceptJudgments().get(0).covered()).isTrue();
                softly.assertThat(judgment.wrongConcepts()).isEmpty();
                softly.assertThat(judgment.structureLevel()).isEqualTo(InterviewStructureLevel.CONCLUSION_FIRST);
                softly.assertThat(judgment.offTopic()).isFalse();
                softly.assertThat(judgment.irrelevantStatementCount()).isZero();
                softly.assertThat(judgment.improvementSuggestion()).isEqualTo(SUGGESTION);
            }));
        }

        @Test
        void 같은_필드가_두_번_나오면_마지막_값을_쓴다() {
            // given
            String content = """
                    {"conceptJudgments":[],"wrongConcepts":["처음"],"structureLevel":"UNCLEAR",\
                    "offTopic":false,"irrelevantStatementCount":0,"improvementSuggestion":"제안",\
                    "wrongConcepts":["마지막"]}""";

            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(content);

            // then
            assertThat(result).hasValueSatisfying(judgment ->
                    assertThat(judgment.wrongConcepts()).containsExactly("마지막"));
        }

        @Test
        void 문자열_속_실제_줄바꿈을_허용한다() {
            // given
            String content = 응답(CONCEPT_NAME, "**제목**\n\n본문");

            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(content);

            // then
            assertThat(result).hasValueSatisfying(judgment ->
                    assertThat(judgment.improvementSuggestion()).isEqualTo("**제목**\n\n본문"));
        }

        @Test
        void 코드_블록으로_감싼_응답을_변환한다() {
            // given
            String content = "```json\n" + 응답(CONCEPT_NAME, SUGGESTION) + "\n```";

            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(content);

            // then
            assertThat(result).hasValueSatisfying(judgment ->
                    assertThat(judgment.conceptJudgments().get(0).name()).isEqualTo(CONCEPT_NAME));
        }

        @Test
        void 필수_필드가_빠지면_빈_값을_돌려준다() {
            // given
            String content = """
                    {"conceptJudgments":[],"wrongConcepts":[],"offTopic":false,\
                    "irrelevantStatementCount":0,"improvementSuggestion":"제안"}""";

            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(content);

            // then
            assertThat(result).isEmpty();
        }

        @Test
        void 필수_값이_null이면_빈_값을_돌려준다() {
            // given
            String nullJudgment = "null";
            String nullConceptJudgments = """
                    {"conceptJudgments":null,"wrongConcepts":[],"structureLevel":"UNCLEAR",\
                    "offTopic":false,"irrelevantStatementCount":0,"improvementSuggestion":"제안"}""";
            String nullConceptElement = """
                    {"conceptJudgments":[null],"wrongConcepts":[],"structureLevel":"UNCLEAR",\
                    "offTopic":false,"irrelevantStatementCount":0,"improvementSuggestion":"제안"}""";
            String nullWrongConcepts = """
                    {"conceptJudgments":[],"wrongConcepts":null,"structureLevel":"UNCLEAR",\
                    "offTopic":false,"irrelevantStatementCount":0,"improvementSuggestion":"제안"}""";
            String nullStructureLevel = """
                    {"conceptJudgments":[],"wrongConcepts":[],"structureLevel":null,\
                    "offTopic":false,"irrelevantStatementCount":0,"improvementSuggestion":"제안"}""";

            // when & then
            assertSoftly(softly -> {
                softly.assertThat(parser.parse(nullJudgment)).isEmpty();
                softly.assertThat(parser.parse(nullConceptJudgments)).isEmpty();
                softly.assertThat(parser.parse(nullConceptElement)).isEmpty();
                softly.assertThat(parser.parse(nullWrongConcepts)).isEmpty();
                softly.assertThat(parser.parse(nullStructureLevel)).isEmpty();
            });
        }

        @Test
        void 잘린_응답이면_빈_값을_돌려준다() {
            // given
            String full = 응답(CONCEPT_NAME, SUGGESTION);
            String truncated = full.substring(0, full.length() / 2);

            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(truncated);

            // then
            assertThat(result).isEmpty();
        }

        @Test
        void 비어_있으면_빈_값을_돌려준다() {
            // when & then
            assertSoftly(softly -> {
                softly.assertThat(parser.parse(null)).isEmpty();
                softly.assertThat(parser.parse("  ")).isEmpty();
            });
        }
    }

    @Nested
    @DisplayName("개념명을 정규화할 때")
    class NormalizeConceptName {

        @Test
        void 종류_태그를_지운다() {
            // when
            Optional<InterviewGradingJudgmentDto> essential = parser.parse(응답("[ESSENTIAL] " + CONCEPT_NAME, SUGGESTION));
            Optional<InterviewGradingJudgmentDto> supplementary = parser.parse(응답("[SUPPLEMENTARY] " + CONCEPT_NAME, SUGGESTION));

            // then
            assertSoftly(softly -> {
                softly.assertThat(essential).map(this::첫_개념명).hasValue(CONCEPT_NAME);
                softly.assertThat(supplementary).map(this::첫_개념명).hasValue(CONCEPT_NAME);
            });
        }

        @Test
        void 목록_기호와_앞뒤_공백을_지운다() {
            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(응답("  - [ESSENTIAL] " + CONCEPT_NAME + " ", SUGGESTION));

            // then
            assertThat(result).map(this::첫_개념명).hasValue(CONCEPT_NAME);
        }

        @Test
        void 개념명_자체의_선행_하이픈은_지우지_않는다() {
            // given
            String jvmOption = "-XX:MaxMetaspaceSize로 메타스페이스 상한을 지정하는 대응을 제시";
            String nodeFlag = "--trace-gc로 Mark-Sweep 후에도 힙이 줄지 않으면 누수를 의심한다고 언급";
            String negativeNumber = "-5부터 256까지의 정수는 미리 생성해 공유하는 작은 정수 캐싱을 설명";

            // when & then
            assertSoftly(softly -> {
                softly.assertThat(parser.parse(응답(jvmOption, SUGGESTION))).map(this::첫_개념명).hasValue(jvmOption);
                softly.assertThat(parser.parse(응답(nodeFlag, SUGGESTION))).map(this::첫_개념명).hasValue(nodeFlag);
                softly.assertThat(parser.parse(응답(negativeNumber, SUGGESTION))).map(this::첫_개념명).hasValue(negativeNumber);
                softly.assertThat(parser.parse(응답("- " + jvmOption, SUGGESTION))).map(this::첫_개념명).hasValue(jvmOption);
                softly.assertThat(parser.parse(응답("-[ESSENTIAL] " + CONCEPT_NAME, SUGGESTION))).map(this::첫_개념명).hasValue(CONCEPT_NAME);
            });
        }

        @Test
        void 이름_중간의_대괄호는_지우지_않는다() {
            // given
            String name = "배열 [0] 인덱스 접근";

            // when
            Optional<InterviewGradingJudgmentDto> result = parser.parse(응답(name, SUGGESTION));

            // then
            assertThat(result).map(this::첫_개념명).hasValue(name);
        }

        private String 첫_개념명(InterviewGradingJudgmentDto judgment) {
            InterviewConceptJudgmentDto first = judgment.conceptJudgments().get(0);
            return first.name();
        }
    }
}
