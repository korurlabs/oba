package com.korur.oba.connect.nvd.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.nvd.entity.NvdCpeProduct;

/**
 * Reads and writes the applications whose CVEs are imported.
 */
@Repository
public interface NvdCpeProductRepository
        extends JpaRepository<NvdCpeProduct, UUID>, JpaSpecificationExecutor<NvdCpeProduct> {

    /**
     * Finds every application, the never imported first and then the longest waiting, so a run that
     * stops early leaves the most recently imported ones for the next run.
     *
     * @return the applications
     */
    @Query("SELECT p FROM NvdCpeProduct p ORDER BY p.cvesModifiedThrough ASC NULLS FIRST, p.cpeVendor, p.cpeProduct")
    List<NvdCpeProduct> findAllInImportOrder();
}
