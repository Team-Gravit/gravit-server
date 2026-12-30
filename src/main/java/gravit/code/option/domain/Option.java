package gravit.code.option.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Option {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "explanation", nullable = false)
    private String explanation;

    @Column(name = "is_answer", nullable = false)
    private boolean isAnswer;

    @Column(name = "problem_id", nullable = false)
    private long problemId;

    @Column(name = "seq", updatable = false)
    private Short seq;

    @Builder(access = AccessLevel.PRIVATE)
    private Option(
            String content,
            String explanation,
            boolean isAnswer,
            long problemId,
            Short seq
    ) {
        this.content = content;
        this.explanation = explanation;
        this.isAnswer = isAnswer;
        this.problemId = problemId;
        this.seq = seq;
    }

    public static Option create(
            String content,
            String explanation,
            boolean isAnswer,
            long problemId
    ) {
        return Option.builder()
                .content(content)
                .explanation(explanation)
                .isAnswer(isAnswer)
                .problemId(problemId)
                .build();
    }

    public static Option create(
            String content,
            String explanation,
            boolean isAnswer,
            long problemId,
            Short seq
    ) {
        return Option.builder()
                .content(content)
                .explanation(explanation)
                .isAnswer(isAnswer)
                .problemId(problemId)
                .seq(seq)
                .build();
    }

    public void update(
            String content,
            String explanation,
            boolean isAnswer
    ){
        this.content = content;
        this.explanation = explanation;
        this.isAnswer = isAnswer;
    }
}
