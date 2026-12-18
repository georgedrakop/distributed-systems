package com.hua.mygov.govapp.controller.mvc;

import com.hua.mygov.govapp.controller.mvc.AdminMvcController.ScheduleEntryForm;
import com.hua.mygov.govapp.controller.mvc.AdminMvcController.ScheduleForm;
import com.hua.mygov.govapp.controller.mvc.AdminMvcController.ScheduleRow;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ServiceSchedule;
import com.hua.mygov.govapp.core.security.CurrentUserProvider;
import com.hua.mygov.govapp.core.service.exception.BusinessRuleException;
import com.hua.mygov.govapp.core.service.features.admin.ApplicationTypeAdminService;
import com.hua.mygov.govapp.core.service.features.admin.DepartmentAdminService;
import com.hua.mygov.govapp.core.service.features.admin.DocumentRequirementAdminService;
import com.hua.mygov.govapp.core.service.features.admin.StaffAccountService;
import com.hua.mygov.govapp.core.service.features.admin.StatisticsService;
import com.hua.mygov.govapp.core.service.model.ServiceCommands.ScheduleEntryCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Α1 της αναφοράς UX: σελίδα ωραρίου ραντεβού ανά τμήμα (UC-15) για τον admin.
 * Ο controller καλείται απευθείας, χωρίς Spring context και χωρίς Docker.
 */
class AdminScheduleMvcTest {

    DepartmentAdminService departmentAdminService = mock(DepartmentAdminService.class);
    CurrentUserProvider currentUser = mock(CurrentUserProvider.class);
    AdminMvcController controller = new AdminMvcController(departmentAdminService,
            mock(ApplicationTypeAdminService.class), mock(DocumentRequirementAdminService.class),
            mock(StaffAccountService.class), mock(StatisticsService.class), currentUser);
    Department department;

    @BeforeEach
    void setUp() {
        department = new Department();
        department.setName("Δημοτολόγιο");
        ReflectionTestUtils.setField(department, "id", 7L);
        when(currentUser.requiredAdminId()).thenReturn(1L);
        when(departmentAdminService.getDepartment(7L)).thenReturn(department);
    }

    @Test
    @SuppressWarnings("unchecked")
    void get_showsSevenDaysFromMonday_withGreekLabels_andCurrentSchedule() {
        when(departmentAdminService.getSchedule(7L)).thenReturn(List.of(slot(DayOfWeek.TUESDAY, 8, 30, 14, 30, 15)));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.scheduleForm(7L, model);

        assertThat(view).isEqualTo("admin/schedule");
        assertThat(model.get("department")).isSameAs(department);
        List<ScheduleRow> rows = (List<ScheduleRow>) model.get("rows");
        assertThat(rows).hasSize(7);
        assertThat(rows).extracting(ScheduleRow::label)
                .containsExactly("Δευτέρα", "Τρίτη", "Τετάρτη", "Πέμπτη", "Παρασκευή", "Σάββατο", "Κυριακή");
        assertThat(rows.get(1)).isEqualTo(new ScheduleRow(DayOfWeek.TUESDAY, "Τρίτη", true,
                LocalTime.of(8, 30), LocalTime.of(14, 30), 15));
        assertThat(rows.get(0).open()).isFalse();                         // Δευτέρα: χωρίς ωράριο, κλειστή
        assertThat(rows.get(0).openTime()).isEqualTo(AdminMvcController.DEFAULT_OPEN);
    }

    @Test
    void get_newDepartmentWithoutSchedule_allDaysClosed() {
        when(departmentAdminService.getSchedule(7L)).thenReturn(List.of());
        ExtendedModelMap model = new ExtendedModelMap();

        controller.scheduleForm(7L, model);

        @SuppressWarnings("unchecked")
        List<ScheduleRow> rows = (List<ScheduleRow>) model.get("rows");
        assertThat(rows).noneMatch(ScheduleRow::open);
    }

    @Test
    @SuppressWarnings("unchecked")
    void post_savesOnlyOpenDays_andRedirectsWithSuccess() {
        ScheduleForm form = form(
                entry(DayOfWeek.MONDAY, true, 9, 0, 13, 0, 30),
                entry(DayOfWeek.TUESDAY, false, 9, 0, 13, 0, 30),          // κλειστή: δεν αποθηκεύεται
                entry(DayOfWeek.WEDNESDAY, true, 10, 0, 14, 0, 20));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String view = controller.saveSchedule(7L, form, new BeanPropertyBindingResult(form, "scheduleForm"),
                redirect, new ExtendedModelMap());

        assertThat(view).isEqualTo("redirect:/admin/departments/7/schedule");
        ArgumentCaptor<List<ScheduleEntryCommand>> saved = ArgumentCaptor.forClass(List.class);
        verify(departmentAdminService).setSchedule(eq(1L), eq(7L), saved.capture());
        assertThat(saved.getValue()).containsExactly(
                new ScheduleEntryCommand(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(13, 0), 30),
                new ScheduleEntryCommand(DayOfWeek.WEDNESDAY, LocalTime.of(10, 0), LocalTime.of(14, 0), 20));
        assertThat((String) redirect.getFlashAttributes().get("successMessage")).contains("Δημοτολόγιο");
    }

    @Test
    @SuppressWarnings("unchecked")
    void post_invalidSchedule_showsFormAgainWithErrorAndWhatWasTyped() {
        when(departmentAdminService.setSchedule(eq(1L), eq(7L), anyList()))
                .thenThrow(new BusinessRuleException("Η ώρα έναρξης πρέπει να είναι πριν από τη λήξη (Δευτέρα)."));
        ScheduleForm form = form(entry(DayOfWeek.MONDAY, true, 14, 0, 9, 0, 30));
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.saveSchedule(7L, form, new BeanPropertyBindingResult(form, "scheduleForm"),
                new RedirectAttributesModelMap(), model);

        assertThat(view).isEqualTo("admin/schedule");
        assertThat((String) model.get("errorMessage")).contains("Δευτέρα").contains("Το ωράριο δεν άλλαξε");
        List<ScheduleRow> rows = (List<ScheduleRow>) model.get("rows");
        assertThat(rows.get(0).openTime()).isEqualTo(LocalTime.of(14, 0));   // κρατά ό,τι έγραψε ο admin
        assertThat(rows.get(0).closeTime()).isEqualTo(LocalTime.of(9, 0));
    }

    @Test
    void post_allDaysClosed_savesEmptySchedule_withClearMessage() {
        ScheduleForm form = form(entry(DayOfWeek.MONDAY, false, 9, 0, 13, 0, 30));
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller.saveSchedule(7L, form, new BeanPropertyBindingResult(form, "scheduleForm"), redirect,
                new ExtendedModelMap());

        verify(departmentAdminService).setSchedule(eq(1L), eq(7L), eq(List.of()));
        assertThat((String) redirect.getFlashAttributes().get("successMessage")).contains("δεν δέχεται πλέον ραντεβού");
    }

    @Test
    void dayLabel_isGreek() {
        assertThat(DepartmentAdminService.dayLabel(DayOfWeek.MONDAY)).isEqualTo("Δευτέρα");
        assertThat(DepartmentAdminService.dayLabel(DayOfWeek.SUNDAY)).isEqualTo("Κυριακή");
    }

    // ---------- helpers

    private static ServiceSchedule slot(DayOfWeek day, int fromH, int fromM, int toH, int toM, int minutes) {
        ServiceSchedule s = new ServiceSchedule();
        s.setDayOfWeek(day);
        s.setOpenTime(LocalTime.of(fromH, fromM));
        s.setCloseTime(LocalTime.of(toH, toM));
        s.setSlotMinutes(minutes);
        return s;
    }

    private static ScheduleEntryForm entry(DayOfWeek day, boolean open, int fromH, int fromM, int toH, int toM,
                                           int minutes) {
        ScheduleEntryForm e = new ScheduleEntryForm();
        e.setDayOfWeek(day);
        e.setOpen(open);
        e.setOpenTime(LocalTime.of(fromH, fromM));
        e.setCloseTime(LocalTime.of(toH, toM));
        e.setSlotMinutes(minutes);
        return e;
    }

    private static ScheduleForm form(ScheduleEntryForm... entries) {
        ScheduleForm form = new ScheduleForm();
        form.setEntries(new java.util.ArrayList<>(List.of(entries)));
        return form;
    }
}
