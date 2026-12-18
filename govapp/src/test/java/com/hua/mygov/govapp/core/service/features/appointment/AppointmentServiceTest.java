package com.hua.mygov.govapp.core.service.features.appointment;

import com.hua.mygov.govapp.core.model.entity.Appointment;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ServiceSchedule;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Appointmentstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.repository.*;
import com.hua.mygov.govapp.core.service.TestData;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.exception.ConflictException;
import com.hua.mygov.govapp.core.service.exception.ForbiddenException;
import com.hua.mygov.govapp.core.service.exception.NotFoundException;
import com.hua.mygov.govapp.core.service.features.common.ActorLoader;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.BookAppointmentCommand;
import com.hua.mygov.govapp.core.service.model.ServiceResults.Slot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.*;
import java.util.List;
import java.util.Optional;

import static com.hua.mygov.govapp.core.service.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AppointmentServiceTest {

    // Δευτέρα 7/12/2026 12:00 ώρα Αθήνας
    Clock clock = Clock.fixed(ZonedDateTime.of(2026, 12, 7, 12, 0, 0, 0, ZoneId.of("Europe/Athens")).toInstant(),
            ZoneId.of("Europe/Athens"));
    LocalDate tuesday = LocalDate.of(2026, 12, 8);

    AppointmentRepository appointments = mock(AppointmentRepository.class);
    ServiceScheduleRepository schedules = mock(ServiceScheduleRepository.class);
    DepartmentRepository departments = mock(DepartmentRepository.class);
    ApplicationRepository applications = mock(ApplicationRepository.class);
    UserRepository users = mock(UserRepository.class);
    PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);

    AppointmentService service;

    Department dep = department(1);
    Department otherDep = department(2);
    User citizen = user(10, Role.CITIZEN, null);
    User otherEmployee = user(21, Role.EMPLOYEE, otherDep);

    @BeforeEach
    void setUp() {
        service = new AppointmentService(appointments, schedules, departments, applications,
                new ActorLoader(users), txManager, clock);
        when(users.findById(10L)).thenReturn(Optional.of(citizen));
        when(users.findById(21L)).thenReturn(Optional.of(otherEmployee));
        when(departments.findById(1L)).thenReturn(Optional.of(dep));
        when(departments.existsById(1L)).thenReturn(true);

        ServiceSchedule w = new ServiceSchedule();
        w.setDepartment(dep);
        w.setDayOfWeek(DayOfWeek.TUESDAY);
        w.setOpenTime(LocalTime.of(9, 0));
        w.setCloseTime(LocalTime.of(10, 0));
        w.setSlotMinutes(15);
        when(schedules.findByDepartmentIdAndDayOfWeekOrderByOpenTimeAsc(eq(1L), any())).thenReturn(List.of());
        when(schedules.findByDepartmentIdAndDayOfWeekOrderByOpenTimeAsc(1L, DayOfWeek.TUESDAY)).thenReturn(List.of(w));
    }

    @Test
    void availableSlots_excludesBooked() {
        Appointment booked = new Appointment();
        booked.setStartTime(LocalTime.of(9, 15));
        booked.setEndTime(LocalTime.of(9, 30));
        when(appointments.findByDepartmentIdAndDateAndStatus(1L, tuesday, Appointmentstatus.SCHEDULED))
                .thenReturn(List.of(booked));

        List<Slot> slots = service.availableSlots(1L, tuesday);

        assertThat(slots).extracting(Slot::startTime)
                .containsExactly(LocalTime.of(9, 0), LocalTime.of(9, 30), LocalTime.of(9, 45));
    }

    @Test
    void book_inThePast_is400() { // T12
        assertThatThrownBy(() -> service.book(10L, new BookAppointmentCommand(1L, LocalDate.of(2026, 12, 1),
                LocalTime.of(9, 0), null)))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void book_outsideSchedule_is400() { // T12
        assertThatThrownBy(() -> service.book(10L, new BookAppointmentCommand(1L, tuesday, LocalTime.of(11, 0), null)))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> service.book(10L, new BookAppointmentCommand(1L, tuesday, LocalTime.of(9, 10), null)))
                .isInstanceOf(BusinessRuleException.class); // όχι σε όριο slot
    }

    @Test
    void book_valid_isScheduledWithSlotEnd() {
        when(appointments.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        Appointment a = service.book(10L, new BookAppointmentCommand(1L, tuesday, LocalTime.of(9, 30), null));

        assertThat(a.getStatus()).isEqualTo(Appointmentstatus.SCHEDULED);
        assertThat(a.getEndTime()).isEqualTo(LocalTime.of(9, 45));
    }

    @Test
    void book_concurrentLoserGetsExclusionViolation_is409() { // T13: ο έλεγχος στον κώδικα πέρασε, η βάση απέρριψε
        when(appointments.existsOverlapping(any(), any(), any(), any())).thenReturn(false);
        when(appointments.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException(
                "conflicting key value violates exclusion constraint \"" + Appointment.NO_OVERLAP_CONSTRAINT + "\""));

        assertThatThrownBy(() -> service.book(10L, new BookAppointmentCommand(1L, tuesday, LocalTime.of(9, 0), null)))
                .isInstanceOf(ConflictException.class);
        verify(txManager).rollback(any());
    }

    @Test
    void cancel_foreignAppointment_is404() { // T14
        // Η γραμμή κλειδώνεται (FOR UPDATE, Π8) και μετά ελέγχεται ο ιδιοκτήτης: ξένο ραντεβού -> 404
        Appointment foreign = withId(new Appointment(), 5);
        foreign.setUser(TestData.user(99, Role.CITIZEN, null));
        foreign.setStatus(Appointmentstatus.SCHEDULED);
        when(appointments.findByIdForUpdate(5L)).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.cancelByCitizen(10L, 5L)).isInstanceOf(NotFoundException.class);

        when(appointments.findByIdForUpdate(6L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.cancelByCitizen(10L, 6L)).isInstanceOf(NotFoundException.class);
        verify(appointments, never()).save(any());
    }

    @Test
    void cancelByEmployee_withoutReason_is400() { // BR-05
        assertThatThrownBy(() -> service.cancelByEmployee(21L, 5L, " ")).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void complete_appointmentOfOtherDepartment_is403() {
        Appointment a = withId(new Appointment(), 5);
        a.setDepartment(dep);
        a.setStatus(Appointmentstatus.SCHEDULED);
        a.setDate(tuesday);
        a.setStartTime(LocalTime.of(9, 0));
        when(appointments.findByIdForUpdate(5L)).thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.complete(21L, 5L)).isInstanceOf(ForbiddenException.class);
    }
}
