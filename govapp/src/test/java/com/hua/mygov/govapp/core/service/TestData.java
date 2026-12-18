package com.hua.mygov.govapp.core.service;

import com.hua.mygov.govapp.core.model.entity.*;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;

/** Βοηθητικά αντικείμενα για τα unit tests των services (τα id τα βάζει κανονικά η βάση). */
public final class TestData {

    private TestData() {
    }

    public static <T> T withId(T entity, long id) {
        ReflectionTestUtils.setField(entity, "id", id);
        return entity;
    }

    public static Department department(long id) {
        Department d = withId(new Department(), id);
        d.setName("Τμήμα " + id);
        return d;
    }

    public static User user(long id, Role role, Department department) {
        User u = withId(new User(), id);
        u.setUsername("user" + id);
        u.setEmail("user" + id + "@example.com");
        u.setPassword("hash");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setDepartment(department);
        return u;
    }

    public static ApplicationType type(long id, Department department) {
        ApplicationType t = withId(new ApplicationType(), id);
        t.setName("Τύπος " + id);
        t.setDepartment(department);
        t.setActive(true);
        t.setDeadlineDays(10);
        return t;
    }

    public static Application application(long id, User citizen, ApplicationType type, Applicationstatus status) {
        Application a = withId(new Application(), id);
        a.setUser(citizen);
        a.setApplicationtype(type);
        a.setStatus(status);
        a.setProtocolnumber("MCG-2026-" + String.format("%06d", id));
        a.setSubmittedAt(Instant.parse("2026-12-01T10:00:00Z"));
        return a;
    }
}
