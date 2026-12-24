package com.korur.oba.connect.nvd.entity;

// 2. Third-party
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.SuperBuilder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.dojo.entity.BaseEntity;

/**
 * One application whose CVEs are imported, a row of shrine.nvd_cpe_products: a macOS bundle id and
 * the CPE vendor and product NVD files the application under. The list is curated in migrations and
 * shared by every organization.
 */
@Entity
@Table(name = "nvd_cpe_products", schema = "shrine")
@SuperBuilder
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
public class NvdCpeProduct extends BaseEntity {

    /**
     * The bundle id a Mac reports for the application, such as com.google.Chrome.
     */
    @Column(name = "bundle_id", length = 255, nullable = false, updatable = false)
    private String bundleId;

    @Column(name = "display_name", length = 100, nullable = false)
    private String displayName;

    @Column(name = "cpe_vendor", length = 100, nullable = false, updatable = false)
    private String cpeVendor;

    @Column(name = "cpe_product", length = 100, nullable = false, updatable = false)
    private String cpeProduct;

    /**
     * End of the last NVD change window imported for the CPE; null while it was never imported.
     */
    @Column(name = "cves_modified_through", columnDefinition = "TIMESTAMP WITH TIME ZONE", nullable = true)
    private Instant cvesModifiedThrough;

    /**
     * Whether the import that set {@link #cvesModifiedThrough} read every window up to the time its run started;
     * false while an import stopped before the present, so the stored CVEs miss NVD's newer changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    @Column(name = "cves_import_complete", nullable = false)
    private boolean cvesImportComplete;
}
