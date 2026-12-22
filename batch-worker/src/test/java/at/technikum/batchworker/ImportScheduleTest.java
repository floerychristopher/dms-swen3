package at.technikum.batchworker;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;

class ImportScheduleTest {
    private static final LocalTime ONE = LocalTime.of(1, 0);

    @Test
    void runsTodayBeforeTheConfiguredTimeAndOtherwiseTomorrow() {
        assertThat(ImportSchedule.nextRun(at("2026-12-22T00:59+01:00"), ONE)).isEqualTo(at("2026-12-22T01:00+01:00"));
        assertThat(ImportSchedule.nextRun(at("2026-12-22T01:00+01:00"), ONE)).isEqualTo(at("2026-12-23T01:00+01:00"));
    }

    @Test
    void keepsLocalTimeAcrossDaylightSaving() {
        assertThat(ImportSchedule.nextRun(at("2026-03-29T01:30+01:00"), ONE)).isEqualTo(at("2026-03-30T01:00+02:00"));
    }

    private static ZonedDateTime at(String time) {
        return ZonedDateTime.parse(time + "[Europe/Vienna]");
    }
}
