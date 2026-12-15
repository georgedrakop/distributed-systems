package com.hua.mygov.govapp.core.service.mapper;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.entity.ApplicationType;
import com.hua.mygov.govapp.core.service.dto.ApplicationView;
import org.springframework.stereotype.Component;

/**
 * Mapper to convert {@link Application} to {@link ApplicationView}.
 */
@Component
public class ApplicationMapper {

    private final UserMapper userMapper;

    public ApplicationMapper(final UserMapper userMapper) {
        if (userMapper == null) throw new NullPointerException();
        this.userMapper = userMapper;
    }

    public ApplicationView convertApplicationToApplicationView(final Application application) {
        if (application == null) {
            return null;
        }
        final ApplicationType type = application.getApplicationtype();
        return new ApplicationView(
                application.getId(),
                application.getProtocolnumber(),
                type == null ? null : type.getId(),
                type == null ? null : type.getName(),
                type == null || type.getDepartment() == null ? null : type.getDepartment().getName(),
                application.getStatus(),
                application.getSubmittedAt(),
                application.isOverdue(),
                this.userMapper.convertUserToUserView(application.getUser()),
                this.userMapper.convertUserToUserView(application.getAssignedEmployee())
        );
    }
}
