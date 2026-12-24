package com.korur.oba.shrine.device.dto;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.shrine.device.entity.Device;

/**
 * Purpose:
 * A Mac of the organization with the open findings Kazan holds for it, oldest first, empty when it has none.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param device       the Mac
 * @param openFindings the open findings of the Mac
 */
public record DeviceFindingsEntry(Device device, List<ComplianceDeviceFindingInternal> openFindings) {
}
