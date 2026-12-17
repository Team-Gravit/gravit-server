package gravit.code.season.batch;

import gravit.code.global.exception.domain.RestApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import static gravit.code.global.exception.domain.CustomErrorCode.ACTIVE_SEASON_NOT_FOUND;

@Component
@RequiredArgsConstructor
@Slf4j
public class SeasonBatchScheduler {

    private final SeasonBatchService seasonBatchService;

    @Scheduled(
            cron = "${scheduler.season.rollover-cron:0 0 0 * * *}",
            zone = "Asia/Seoul"
    )
    public void tryRollover(){
        try{
            seasonBatchService.finalizeAndRollover();
            log.info("Season Rollover 실행");
        }catch (RestApiException e){
            if(e.getErrorCode() == ACTIVE_SEASON_NOT_FOUND){
                log.info("종료 시각이 지난 ACTIVE 시즌이 없어 시즌 롤오버를 건너뜀");
                return;
            }
            throw e;
        }
    }
}
