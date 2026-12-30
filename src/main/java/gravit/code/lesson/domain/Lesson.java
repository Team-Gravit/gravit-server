package gravit.code.lesson.domain;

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
public class Lesson {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "unit_id", nullable = false)
    private long unitId;

    @Column(name = "content_key", length = 64, updatable = false)
    private String contentKey;

    @Builder(access = AccessLevel.PRIVATE)
    private Lesson(
            String title,
            long unitId,
            String contentKey
    ) {
        this.title = title;
        this.unitId = unitId;
        this.contentKey = contentKey;
    }

    public static Lesson create(
            String title,
            long unitId
    ) {
        return Lesson.builder()
                .title(title)
                .unitId(unitId)
                .build();
    }

    public static Lesson create(
            String title,
            long unitId,
            String contentKey
    ) {
        return Lesson.builder()
                .title(title)
                .unitId(unitId)
                .contentKey(contentKey)
                .build();
    }

    public void updateTitle(String title) {
        this.title = title;
    }
}
