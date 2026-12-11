package gravit.code.league.dto.internal;

import gravit.code.global.consts.TimeZoneConst;
import gravit.code.season.domain.Season;
import jakarta.validation.constraints.NotNull;
import lombok.AccessLevel;
import lombok.Builder;

import java.time.OffsetDateTime;

@Builder(access = AccessLevel.PRIVATE)
public record CurrentSeasonDto(

        @NotNull
        String nowSeason,

        @NotNull
        OffsetDateTime seasonStartsAt,

        @NotNull
        OffsetDateTime seasonEndsAt,

        @NotNull
        OffsetDateTime serverNow
) {
    private static final String SEASON_NAME_PREFIX = "시즌 ";

    public static CurrentSeasonDto of(
            Season season,
            OffsetDateTime serverNow
    ) {
        return CurrentSeasonDto.builder()
                .nowSeason(SEASON_NAME_PREFIX + season.getSeasonKey())
                .seasonStartsAt(season.getStartsAt().atZone(TimeZoneConst.KST).toOffsetDateTime())
                .seasonEndsAt(season.getEndsAt().atZone(TimeZoneConst.KST).toOffsetDateTime())
                .serverNow(serverNow)
                .build();
    }
}
