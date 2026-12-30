package com.korur.oba.apps.skills.signing.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.signing.dto.embedded.SigningKey;
import com.korur.oba.apps.skills.signing.dto.response.SigningKeyResponse;
import com.korur.oba.apps.skills.signing.helper.SigningKeyProvider;
import com.korur.oba.apps.skills.signing.mapper.SigningKeyMapper;
import com.korur.oba.apps.skills.signing.service.SigningQueryService;

/**
 * The {@link SigningQueryService} implementation.
 */
@Service
@RequiredArgsConstructor
public class SigningQueryServiceImpl implements SigningQueryService {

    private final SigningKeyProvider keyProvider;
    private final SigningKeyMapper signingKeyMapper;

    @Override
    public List<SigningKeyResponse> getSigningKeys() {
        return signingKeyMapper.toResponses(keyProvider.getTrustedKeys());
    }
}
