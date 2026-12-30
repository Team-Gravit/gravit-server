package gravit.code.answer.domain;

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
public class Answer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "content", nullable = false)
    private String content;

    @Column(name = "explanation", columnDefinition = "TEXT", nullable = false)
    private String explanation;

    @Column(name = "problem_id")
    private long problemId;

    @Column(name = "seq", updatable = false)
    private Short seq;

    @Builder(access = AccessLevel.PRIVATE)
    private Answer(
            String content,
            String explanation,
            long problemId,
            Short seq
    ) {
        this.content = content;
        this.explanation = explanation;
        this.problemId = problemId;
        this.seq = seq;
    }

    public static Answer create(
            String content,
            String explanation,
            long problemId
    ){
        return Answer.builder()
                .content(content)
                .explanation(explanation)
                .problemId(problemId)
                .build();
    }

    public static Answer create(
            String content,
            String explanation,
            long problemId,
            Short seq
    ){
        return Answer.builder()
                .content(content)
                .explanation(explanation)
                .problemId(problemId)
                .seq(seq)
                .build();
    }

    public void update(
            String content,
            String explanation
    ){
        this.content = content;
        this.explanation = explanation;
    }
}
