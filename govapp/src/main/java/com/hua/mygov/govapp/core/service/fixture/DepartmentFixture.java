package com.hua.mygov.govapp.core.service.fixture;

import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.ServiceSchedule;
import com.hua.mygov.govapp.core.model.repository.DepartmentRepository;
import com.hua.mygov.govapp.core.model.repository.ServiceScheduleRepository;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;

/** Τμήματα του Δήμου και ωράριο ραντεβού (Δευτέρα έως Παρασκευή, 09:00-13:00, ανά 30 λεπτά). */
@Component
public final class DepartmentFixture {

    private static final Logger LOGGER = LoggerFactory.getLogger(DepartmentFixture.class);

    static final String REGISTRY = "Δημοτολόγιο";
    static final String TECHNICAL = "Τεχνικές Υπηρεσίες";
    static final String SOCIAL = "Κοινωνική Υπηρεσία";

    private final DepartmentRepository departmentRepository;
    private final ServiceScheduleRepository scheduleRepository;

    public DepartmentFixture(final DepartmentRepository departmentRepository,
                             final ServiceScheduleRepository scheduleRepository) {
        this.departmentRepository = departmentRepository;
        this.scheduleRepository = scheduleRepository;
    }

    @PostConstruct
    public void run() {
        if (this.departmentRepository.count() > 0) {
            return;
        }
        final List<Department> departments = List.of(
                department(REGISTRY, "Πιστοποιητικά και βεβαιώσεις δημοτών."),
                department(TECHNICAL, "Άδειες, οδοποιία, φωτισμός και βλάβες."),
                department(SOCIAL, "Επιδόματα και κοινωνική στήριξη.")
        );
        this.departmentRepository.saveAll(departments);

        final List<DayOfWeek> workDays = List.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
        int schedules = 0;
        for (final Department d : departments) {
            for (final DayOfWeek day : workDays) {
                final ServiceSchedule s = new ServiceSchedule();
                s.setDepartment(d);
                s.setDayOfWeek(day);
                s.setOpenTime(LocalTime.of(9, 0));
                s.setCloseTime(LocalTime.of(13, 0));
                s.setSlotMinutes(30);
                this.scheduleRepository.save(s);
                schedules++;
            }
        }
        LOGGER.info("{} departments created", departments.size());
        LOGGER.info("{} schedule entries created", schedules);
    }

    private static Department department(final String name, final String description) {
        final Department d = new Department();
        d.setName(name);
        d.setDescription(description);
        return d;
    }
}

