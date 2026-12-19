package com.korur.oba.apps.otak.outreach.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.outreach.dto.response.OutreachTestSendResponse;

/**
 * Read side of the test sends of an organization's outreaches. A test send is read only
 * through its outreach, which is checked in the organization first, so the test sends of
 * another organization's outreach answer the same not found as a missing outreach.
 *
 * @see com.korur.oba.apps.otak.outreach.service.impl.OutreachTestSendQueryServiceImpl
 */
public interface OutreachTestSendQueryService {

    /**
     * Lists every test send of one outreach of the organization, unpaged, newest first.
     *
     * Called by
     * {@link com.korur.oba.apps.otak.outreach.controller.OutreachTestSendController#listOutreachTests}.
     *
     * @param organizationId the organization that owns the outreach, from the checked request header
     * @param outreachId     the outreach identifier
     * @return the test sends, empty when the outreach has none
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.apps.otak.exception.ExceptionDomainOtakError#NOT_OUTREACH_FOUND}
     *         (OTK_NOT_005) when the organization has no outreach with the id
     */
    List<OutreachTestSendResponse> list(UUID organizationId, UUID outreachId);
}
