package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ScheduleEntryCommand;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** UC-15 / T19: μη έγκυρο ωράριο -> 400. */
class AdminServiceScheduleTest {

    private static ScheduleEntryCommand entry(DayOfWeek d, int open, int close, int slot) {
        return new ScheduleEntryCommand(d, LocalTime.of(open, 0), LocalTime.of(close, 0), slot);
    }

    @Test
    void validSchedule_passes() {
        assertThatCode(() -> AdminService.validateSchedule(List.of(
                entry(DayOfWeek.MONDAY, 8, 12, 15),
                entry(DayOfWeek.MONDAY, 13, 15, 15),
                entry(DayOfWeek.TUESDAY, 8, 12, 30)))).doesNotThrowAnyException();
    }

    @Test
    void openAfterClose_is400() {
        assertThatThrownBy(() -> AdminService.validateSchedule(List.of(entry(DayOfWeek.MONDAY, 12, 8, 15))))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void overlappingWindowsSameDay_is400() {
        assertThatThrownBy(() -> AdminService.validateSchedule(List.of(
                entry(DayOfWeek.MONDAY, 8, 12, 15),
                entry(DayOfWeek.MONDAY, 11, 14, 15))))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void badSlotLength_is400() {
        assertThatThrownBy(() -> AdminService.validateSchedule(List.of(entry(DayOfWeek.MONDAY, 8, 9, 2))))
                .isInstanceOf(BusinessRuleException.class);
    }
}
