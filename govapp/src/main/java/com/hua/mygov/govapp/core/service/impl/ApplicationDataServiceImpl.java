package com.hua.mygov.govapp.core.service.impl;

import com.hua.mygov.govapp.core.model.entity.Application;
import com.hua.mygov.govapp.core.model.enums.Applicationstatus;
import com.hua.mygov.govapp.core.model.repository.ApplicationRepository;
import com.hua.mygov.govapp.core.service.ApplicationDataService;
import com.hua.mygov.govapp.core.service.mapper.ApplicationMapper;
import com.hua.mygov.govapp.core.service.dto.ApplicationView;
import com.hua.mygov.govapp.core.service.dto.PageView;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link ApplicationDataService}.
 */
@Service
@Transactional(readOnly = true)
public class ApplicationDataServiceImpl implements ApplicationDataService {

    private final ApplicationRepository applicationRepository;
    private final ApplicationMapper applicationMapper;

    public ApplicationDataServiceImpl(final ApplicationRepository applicationRepository,
                                      final ApplicationMapper applicationMapper) {
        if (applicationRepository == null) throw new NullPointerException();
        if (applicationMapper == null) throw new NullPointerException();
        this.applicationRepository = applicationRepository;
        this.applicationMapper = applicationMapper;
    }

    @Override
    public PageView<ApplicationView> getActiveApplications(final int page, final int size) {
        final Page<Application> applicationPage =
                this.applicationRepository.findByStatus(Applicationstatus.PENDING, PageView.request(page, size));
        return PageView.of(applicationPage, this.applicationMapper::convertApplicationToApplicationView);
    }
}
