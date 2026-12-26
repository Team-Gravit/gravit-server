package gravit.code.season.batch;

import gravit.code.global.exception.domain.CustomErrorCode;
import gravit.code.global.exception.domain.RestApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.support.CronExpression;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SeasonBatchSchedulerTest {

    @Mock
    SeasonBatchService seasonBatchService;

    @InjectMocks
    SeasonBatchScheduler scheduler;

    private static final String ROLLOVER_CRON = "0 0 0 * * *";

    @Nested
    @DisplayName("finalizeAndRollover 실행 테스트")
    class WhenTryRollover {

        @Test
        void 정상_실행_시_finalizeAndRollover를_한_번_호출한다() {
            doNothing().when(seasonBatchService).finalizeAndRollover();

            scheduler.tryRollover();

            verify(seasonBatchService, times(1)).finalizeAndRollover();
        }

        @Test
        void ACTIVE_시즌이_없으면_예외를_삼키고_정상_종료한다() {
            doThrow(new RestApiException(CustomErrorCode.ACTIVE_SEASON_NOT_FOUND))
                    .when(seasonBatchService).finalizeAndRollover();

            assertThatNoException().isThrownBy(() -> scheduler.tryRollover());
        }

        @Test
        void 그_외_RestApiException은_호출자로_전파된다() {
            doThrow(new RestApiException(CustomErrorCode.USER_NOT_FOUND))
                    .when(seasonBatchService).finalizeAndRollover();

            assertThatThrownBy(() -> scheduler.tryRollover())
                    .isInstanceOf(RestApiException.class);
        }
    }

    @Nested
    @DisplayName("Scheduler 발동 테스트")
    class CronScheduleVerification {

        private CronExpression cron;

        @BeforeEach
        void setUp() {
            cron = CronExpression.parse(ROLLOVER_CRON);
        }

        @Test
        void 시즌_경계일_자정에_발동한다() {
            // given
            LocalDateTime beforeBoundary = LocalDateTime.of(2026, 12, 31, 23, 59, 59);

            // when
            LocalDateTime next = cron.next(beforeBoundary);

            // then
            assertThat(next).isEqualTo(LocalDateTime.of(2027, 1, 1, 0, 0, 0));
        }

        @Test
        void 경계일_자정_실행을_놓치면_다음_날_자정에_다시_발동한다() {
            // given
            LocalDateTime afterBoundary = LocalDateTime.of(2027, 1, 1, 0, 0, 1);

            // when
            LocalDateTime next = cron.next(afterBoundary);

            // then
            assertThat(next).isEqualTo(LocalDateTime.of(2027, 1, 2, 0, 0, 0));
        }
    }
}
