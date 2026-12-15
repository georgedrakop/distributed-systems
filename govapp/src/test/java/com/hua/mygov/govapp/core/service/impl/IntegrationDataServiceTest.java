package com.hua.mygov.govapp.core.service.impl;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.enums.Role;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.ApplicationRepository;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.mapper.ApplicationMapper;
import com.hua.mygov.govapp.core.service.mapper.UserMapper;
import com.hua.mygov.govapp.core.service.dto.ApplicationView;
import com.hua.mygov.govapp.core.service.dto.PageView;
import com.hua.mygov.govapp.core.service.dto.UserView;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Integration API: φίλτρο «ενεργά», σελιδοποίηση και DTO χωρίς ευαίσθητα πεδία. */
class IntegrationDataServiceTest {

    UserRepository users = mock(UserRepository.class);
    ApplicationRepository applications = mock(ApplicationRepository.class);
    UserMapper userMapper = new UserMapper();
    UserDataServiceImpl userService = new UserDataServiceImpl(users, userMapper);
    ApplicationDataServiceImpl applicationService =
            new ApplicationDataServiceImpl(applications, new ApplicationMapper(userMapper));

    @Test
    void activeUsers_queriesOnlyActive_sortedById_andMapsPageMetadata() {
        User citizen = user(7L, "maria", Role.CITIZEN, null);
        when(users.findByStatus(eq(UserStatus.ACTIVE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(citizen), PageRequest.of(2, 1), 5));

        PageView<UserView> result = userService.getActiveUsers(2, 1);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(users).findByStatus(eq(UserStatus.ACTIVE), pageable.capture());
        assertThat(pageable.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageable.getValue().getPageSize()).isEqualTo(1);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "id"));

        assertThat(result.page()).isEqualTo(2);
        assertThat(result.size()).isEqualTo(1);
        assertThat(result.totalElements()).isEqualTo(5);
        assertThat(result.totalPages()).isEqualTo(5);
        assertThat(result.content()).singleElement().satisfies(view -> {
            assertThat(view.id()).isEqualTo(7L);
            assertThat(view.username()).isEqualTo("maria");
            assertThat(view.role()).isEqualTo(Role.CITIZEN);
        });
    }

    @Test
    void activeApplications_queriesOnlyPending_andNestsCitizen() {
        Department department = new Department();
        department.setName("Δημοτολόγιο");
        ReflectionTestUtils.setField(department, "id", 3L);
        ApplicationType type = new ApplicationType();
        type.setName("Πιστοποιητικό");
        type.setDepartment(department);
        Application application = new Application();
        ReflectionTestUtils.setField(application, "id", 42L);
        application.setProtocolnumber("2026/000042");
        application.setStatus(Applicationstatus.PENDING);
        application.setApplicationtype(type);
        application.setUser(user(7L, "maria", Role.CITIZEN, null));
        application.setSubmittedAt(Instant.parse("2026-12-10T09:15:00Z"));
        application.setDescription("προσωπικό κείμενο πολίτη");
        when(applications.findByStatus(eq(Applicationstatus.PENDING), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(application), PageRequest.of(0, 20), 1));

        PageView<ApplicationView> result = applicationService.getActiveApplications(0, 20);

        verify(applications).findByStatus(eq(Applicationstatus.PENDING), any(Pageable.class));
        ApplicationView view = result.content().get(0);
        assertThat(view.protocolNumber()).isEqualTo("2026/000042");
        assertThat(view.applicationTypeName()).isEqualTo("Πιστοποιητικό");
        assertThat(view.departmentName()).isEqualTo("Δημοτολόγιο");
        assertThat(view.citizen().id()).isEqualTo(7L);
        assertThat(view.assignedEmployee()).isNull();
    }

    @Test
    void invalidPaging_is400_withoutQuery() { // IllegalArgumentException -> 400 στο REST API
        assertThatThrownBy(() -> userService.getActiveUsers(-1, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> userService.getActiveUsers(0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> applicationService.getActiveApplications(0, PageView.MAX_SIZE + 1))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(users, applications);
    }

    private static User user(long id, String username, Role role, Department department) {
        User u = new User();
        ReflectionTestUtils.setField(u, "id", id);
        u.setUsername(username);
        u.setEmail(username + "@example.com");
        u.setPassword("hash");
        u.setRole(role);
        u.setStatus(UserStatus.ACTIVE);
        u.setDepartment(department);
        return u;
    }
}
