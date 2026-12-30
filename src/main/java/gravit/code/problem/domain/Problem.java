package gravit.code.problem.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
public class Problem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "problem_type", nullable = false)
    private ProblemType problemType;

    @Column(name = "instruction", nullable = false)
    private String instruction;

    @Column(name = "content", columnDefinition = "text", nullable = false)
    private String content;

    @Column(name = "lesson_id", nullable = false)
    private long lessonId;

    @Column(name = "content_key", length = 64, updatable = false)
    private String contentKey;

    @Builder(access = AccessLevel.PRIVATE)
    private Problem(
            ProblemType problemType,
            String instruction,
            String content,
            long lessonId,
            String contentKey
    ) {
        this.problemType = problemType;
        this.instruction = instruction;
        this.content = content;
        this.lessonId = lessonId;
        this.contentKey = contentKey;
    }

    public static Problem create(
            ProblemType problemType,
            String instruction,
            String content,
            long lessonId
    ) {
        return Problem.builder()
                .problemType(problemType)
                .instruction(instruction)
                .content(content)
                .lessonId(lessonId)
                .build();
    }

    public static Problem create(
            ProblemType problemType,
            String instruction,
            String content,
            long lessonId,
            String contentKey
    ) {
        return Problem.builder()
                .problemType(problemType)
                .instruction(instruction)
                .content(content)
                .lessonId(lessonId)
                .contentKey(contentKey)
                .build();
    }

    public void updateContent(
            String instruction,
            String content
    ){
        this.instruction = instruction;
        this.content = content;
    }
}