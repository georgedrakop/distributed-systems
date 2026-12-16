package com.hua.mygov.govapp.core.service.mapper;

import com.hua.mygov.govapp.core.model.entity.Department;
import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.service.dto.UserView;
import org.springframework.stereotype.Component;

/**
 * Mapper to convert {@link User} to {@link UserView}.
 */
@Component
public class UserMapper {

    public UserView convertUserToUserView(final User user) {
        if (user == null) {
            return null;
        }
        final Department department = user.getDepartment();
        final UserView userView = new UserView(
                user.getId(),
                user.getUsername(),
                user.getRole(),
                user.getStatus(),
                department == null ? null : department.getId(),
                department == null ? null : department.getName(),
                user.getCreatedAt()
        );
        return userView;
    }
}
