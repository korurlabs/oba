package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSNumber;

// 4. Internal
import com.korur.oba.shrine.device.entity.DevicePackage;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Purpose:
 * The app manifest a Mac reads to download, check and install a device package.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@DisplayName("Device package manifest")
class DevicePackageHelperUnitTest {

    private static final String PACKAGE_URL = "https://downloads.example.com/CompanyPortal-Installer.pkg";
    private static final String PACKAGE_SHA256 = "a".repeat(64);
    private static final long PACKAGE_SIZE = 123456789L;

    private final DevicePackageHelper helper = new DevicePackageHelper();

    private static DevicePackage aCompanyPortalPackage() {
        return DevicePackage.builder()
                .identifier("com.microsoft.CompanyPortalMac")
                .displayName("Company Portal")
                .bundleVersion("5.2409.1")
                .packageUrl(PACKAGE_URL)
                .packageSha256(PACKAGE_SHA256)
                .packageSizeBytes(PACKAGE_SIZE)
                .build();
    }

    @Nested
    @DisplayName("Building the manifest of a package")
    class BuildManifest {

        @Test
        @DisplayName("The one asset names the HTTPS address and one SHA-256 over the whole file")
        void asset_pinsTheWholeFile() {
            // Act: the manifest of Company Portal is built.
            NSDictionary manifest = helper.buildManifest(aCompanyPortalPackage());

            // Assert: one item with one software-package asset, its address, its hash and the package size as chunk.
            NSArray items = (NSArray) manifest.objectForKey("items");
            assertThat(items.count()).isEqualTo(1);
            NSDictionary item = (NSDictionary) items.objectAtIndex(0);
            NSArray assets = (NSArray) item.objectForKey("assets");
            assertThat(assets.count()).isEqualTo(1);
            NSDictionary asset = (NSDictionary) assets.objectAtIndex(0);
            assertThat(asset.objectForKey("kind").toJavaObject()).isEqualTo("software-package");
            assertThat(asset.objectForKey("url").toJavaObject()).isEqualTo(PACKAGE_URL);
            assertThat(((NSNumber) asset.objectForKey("sha256-size")).longValue()).isEqualTo(PACKAGE_SIZE);
            NSArray hashes = (NSArray) asset.objectForKey("sha256s");
            assertThat(hashes.count()).isEqualTo(1);
            assertThat(hashes.objectAtIndex(0).toJavaObject()).isEqualTo(PACKAGE_SHA256);
        }

        @Test
        @DisplayName("The metadata names the app, its version, its title and the package size")
        void metadata_namesTheApp() {
            // Act: the manifest of Company Portal is built.
            NSDictionary manifest = helper.buildManifest(aCompanyPortalPackage());

            // Assert: the metadata of the one item describes Company Portal.
            NSDictionary item = (NSDictionary) ((NSArray) manifest.objectForKey("items")).objectAtIndex(0);
            NSDictionary metadata = (NSDictionary) item.objectForKey("metadata");
            assertThat(metadata.objectForKey("bundle-identifier").toJavaObject())
                    .isEqualTo("com.microsoft.CompanyPortalMac");
            assertThat(metadata.objectForKey("bundle-version").toJavaObject()).isEqualTo("5.2409.1");
            assertThat(metadata.objectForKey("kind").toJavaObject()).isEqualTo("software");
            assertThat(metadata.objectForKey("title").toJavaObject()).isEqualTo("Company Portal");
            assertThat(((NSNumber) metadata.objectForKey("sizeInBytes")).longValue()).isEqualTo(PACKAGE_SIZE);
        }
    }
}
