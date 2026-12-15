package com.hua.mygov.govapp.core.service.impl;

import com.hua.mygov.govapp.core.model.entity.User;
import com.hua.mygov.govapp.core.model.enums.UserStatus;
import com.hua.mygov.govapp.core.model.repository.UserRepository;
import com.hua.mygov.govapp.core.service.UserDataService;
import com.hua.mygov.govapp.core.service.mapper.UserMapper;
import com.hua.mygov.govapp.core.service.dto.PageView;
import com.hua.mygov.govapp.core.service.dto.UserView;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link UserDataService}.
 * <p>
 * readOnly: η σελίδα και το πλήθος (count) διαβάζονται στην ίδια συναλλαγή, χωρίς εγγραφές.
 */
@Service
@Transactional(readOnly = true)
public class UserDataServiceImpl implements UserDataService {

    private final UserRepository userRepository;
    private final UserMapper userMapper;

    public UserDataServiceImpl(final UserRepository userRepository, final UserMapper userMapper) {
        if (userRepository == null) throw new NullPointerException();
        if (userMapper == null) throw new NullPointerException();
        this.userRepository = userRepository;
        this.userMapper = userMapper;
    }

    @Override
    public PageView<UserView> getActiveUsers(final int page, final int size) {
        final Page<User> userPage = this.userRepository.findByStatus(UserStatus.ACTIVE, PageView.request(page, size));
        return PageView.of(userPage, this.userMapper::convertUserToUserView);
    }
}
