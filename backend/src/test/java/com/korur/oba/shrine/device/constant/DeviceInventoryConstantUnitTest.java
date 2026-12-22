package com.korur.oba.shrine.device.constant;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Purpose:
 * Pins that the SecurityInfo inventory allowlist never admits a secret of the Mac.
 *
 * Bigger picture:
 * The escrowed recovery key is stored only by FileVault escrow; a secret added to the allowlist would
 * put it in the inventory table in a form any device read returns.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@DisplayName("The SecurityInfo inventory allowlist")
class DeviceInventoryConstantUnitTest {

    /**
     * Purpose:
     * The recovery key and the tokens of the Mac are never on the allowlist.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Test
    @DisplayName("The recovery key and the tokens of the Mac are never allowed")
    void secretsOfTheMac_areNeverAllowed() {
        // Arrange and Act: the allowlist inventory stores SecurityInfo by.
        // Assert: no secret field is on it, and the FileVault state Kazan needs is.
        assertThat(DeviceInventoryConstant.SECURITY_INFO_ALLOWED_FIELDS)
                .doesNotContain("FDE_PersonalRecoveryKeyCMS", "BootstrapToken", "PushMagic", "Token", "UnlockToken")
                .contains("FDE_Enabled");
    }

    /**
     * Purpose:
     * Each inventory command is a well-formed plist naming its request type, and DeviceInformation asks
     * for every field the inventory keeps.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-22
     * @throws Exception when a payload is not well-formed XML
     */
    @Test
    @DisplayName("Each inventory command is a well-formed plist asking for what the inventory keeps")
    void inventoryCommands_areWellFormedAndComplete() throws Exception {
        // Arrange: a parser that reads nothing outside the document.
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);

        // Act
        Document deviceInformation = factory.newDocumentBuilder().parse(new ByteArrayInputStream(
                DeviceInventoryConstant.DEVICE_INFORMATION_COMMAND.getBytes(StandardCharsets.UTF_8)));
        Document securityInfo = factory.newDocumentBuilder().parse(new ByteArrayInputStream(
                DeviceInventoryConstant.SECURITY_INFO_COMMAND.getBytes(StandardCharsets.UTF_8)));
        Document installedApplications = factory.newDocumentBuilder().parse(new ByteArrayInputStream(
                DeviceInventoryConstant.INSTALLED_APPLICATION_LIST_COMMAND.getBytes(StandardCharsets.UTF_8)));
        Document profileList = factory.newDocumentBuilder().parse(new ByteArrayInputStream(
                DeviceInventoryConstant.PROFILE_LIST_COMMAND.getBytes(StandardCharsets.UTF_8)));

        // Assert
        assertThat(deviceInformation.getDocumentElement().getTextContent()).contains("DeviceInformation",
                "SerialNumber", "UDID", "Model", "OSVersion", "BuildVersion", "DeviceName");
        assertThat(securityInfo.getDocumentElement().getTextContent()).contains("SecurityInfo");
        assertThat(installedApplications.getDocumentElement().getTextContent())
                .contains("InstalledApplicationList");
        assertThat(profileList.getDocumentElement().getTextContent()).contains("ProfileList");
        assertThat(DeviceInventoryConstant.INVENTORY_COMMANDS).containsOnlyKeys(
                DeviceInventoryConstant.INVENTORY_REQUEST_TYPES);
    }
}
