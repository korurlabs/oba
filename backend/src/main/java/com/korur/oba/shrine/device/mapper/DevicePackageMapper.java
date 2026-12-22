package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.dto.DevicePackageDefinition;
import com.korur.oba.shrine.device.dto.request.CompanyPortalPackageUpdateRequest;
import com.korur.oba.shrine.device.dto.response.DevicePackageResponse;
import com.korur.oba.shrine.device.entity.DevicePackage;

/**
 * Purpose:
 * Maps device packages to the admin API and the audit log, and a Company Portal registration to the package
 * it stores.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
public class DevicePackageMapper {

    /**
     * Purpose:
     * Maps a Company Portal registration to the package it stores, under Company Portal's fixed bundle
     * identifier and name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param request the validated registration
     * @return the package to store
     */
    public DevicePackageDefinition toCompanyPortalDefinition(CompanyPortalPackageUpdateRequest request) {
        return DevicePackageDefinition.builder()
                .identifier(DevicePackageConstant.COMPANY_PORTAL_IDENTIFIER)
                .displayName(DevicePackageConstant.COMPANY_PORTAL_DISPLAY_NAME)
                .bundleVersion(request.bundleVersion())
                .packageUrl(request.packageUrl())
                .packageSha256(request.packageSha256())
                .packageSizeBytes(request.packageSizeBytes())
                .build();
    }

    /**
     * Purpose:
     * Maps a package to the admin API response.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param devicePackage the stored package
     * @return the response
     */
    public DevicePackageResponse toResponse(DevicePackage devicePackage) {
        return DevicePackageResponse.builder()
                .id(devicePackage.getId())
                .identifier(devicePackage.getIdentifier())
                .displayName(devicePackage.getDisplayName())
                .bundleVersion(devicePackage.getBundleVersion())
                .packageUrl(devicePackage.getPackageUrl())
                .packageSha256(devicePackage.getPackageSha256())
                .packageSizeBytes(devicePackage.getPackageSizeBytes())
                .build();
    }

    /**
     * Purpose:
     * Maps the file a package names to the values of its audit row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param devicePackage the package
     * @return the audited values, in a fixed order
     */
    public Map<String, Object> toAuditValues(DevicePackage devicePackage) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(DevicePackageConstant.AUDIT_FIELD_IDENTIFIER, devicePackage.getIdentifier());
        values.put(DevicePackageConstant.AUDIT_FIELD_BUNDLE_VERSION, devicePackage.getBundleVersion());
        values.put(DevicePackageConstant.AUDIT_FIELD_PACKAGE_URL, devicePackage.getPackageUrl());
        values.put(DevicePackageConstant.AUDIT_FIELD_PACKAGE_SHA256, devicePackage.getPackageSha256());
        values.put(DevicePackageConstant.AUDIT_FIELD_PACKAGE_SIZE_BYTES, devicePackage.getPackageSizeBytes());
        return values;
    }
}
