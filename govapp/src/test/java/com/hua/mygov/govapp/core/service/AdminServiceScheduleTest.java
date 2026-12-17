package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ScheduleEntryCommand;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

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

    @Test
    void setSchedule_locksDepartmentBeforeDeleteAndInsert() { // όπως το lockById του εργαστηρίου
        DepartmentRepository departments = mock(DepartmentRepository.class);
        ServiceScheduleRepository schedules = mock(ServiceScheduleRepository.class);
        UserRepository users = mock(UserRepository.class);
        AdminService service = new AdminService(mock(ApplicationTypeRepository.class),
                mock(DocumentRequirementRepository.class), departments, schedules,
                mock(ApplicationRepository.class), mock(ProblemReportRepository.class), users,
                mock(CatalogService.class), new ActorLoader(users), mock(PasswordEncoder.class), Clock.systemUTC());
        User admin = TestData.user(1, Role.ADMIN, null);
        Department dep = TestData.department(7);
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(departments.lockById(7L)).thenReturn(Optional.of(dep));
        when(schedules.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.setSchedule(1L, 7L, List.of(entry(DayOfWeek.MONDAY, 9, 13, 30)));

        InOrder order = inOrder(departments, schedules);
        order.verify(departments).lockById(7L);              // πρώτα το lock
        order.verify(schedules).deleteByDepartmentId(7L);    // μετά DELETE και INSERT
        order.verify(schedules).save(any());
        verify(departments, never()).findById(any());
    }
}
