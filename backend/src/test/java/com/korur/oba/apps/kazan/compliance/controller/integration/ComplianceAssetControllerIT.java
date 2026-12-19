package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * Purpose:
 * Pins the asset endpoints against the migrated database: a create takes the next number with the asset
 * prefix in force, an update keeps the status when none is given, the retirement reason follows the status, the
 * control links of an asset are replaced, a delete refuses while risks link to the asset and otherwise takes the
 * control links with it, an asset names only a supplier relation of its organization in Otak, and only admins write.
 *
 * Bigger picture:
 * Assets are what the ISO/IEC 27001 risk assessment is about: risks sit on them and controls protect them, so
 * their keys must stay stable for audits and no asset may vanish from under a risk.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-19
 */
@DisplayName("Asset register endpoints")
class ComplianceAssetControllerIT extends AbstractComplianceRegisterIT {

    // The supplier picker of the asset form.
    private static final String SUPPLIER_CANDIDATES = ASSETS + "/supplier-candidates";

    @Nested
    @DisplayName("Creating an asset")
    class CreateAsset {

        @Test
        @DisplayName("The first two assets take KAST-01 and KAST-02 with the default prefix, start ACTIVE, store the stripped name, derive HIGH criticality and record the admin as editor")
        void firstTwoAssets_takeNumbersOneAndTwoWithTheDefaultPrefixAndStartActive() throws Exception {
            // Arrange: a new organization that never set an asset prefix.
            Tenant tenant = newTenant();

            // Act: the admin creates an asset whose name has surrounding spaces, then a second asset.
            ResultActions firstCreate = postAsAdmin(tenant, ASSETS, assetBody(tenant, "  AKS production  ", null, null));
            ResultActions secondCreate = postAsAdmin(tenant, ASSETS, assetBody(tenant, "Laptop", null, null));

            // Assert
            // The first asset takes KAST-01, is ACTIVE with the stripped name and HIGH criticality, and names the admin.
            firstCreate.andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.key").value("KAST-01"))
                    .andExpect(jsonPath("$.data.name").value("AKS production"))
                    .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.criticality").value("HIGH"))
                    .andExpect(jsonPath("$.data.updatedById").value(tenant.admin().getUser().getId().toString()));
            // The second asset takes the next number.
            secondCreate.andExpect(jsonPath("$.data.key").value("KAST-02"));
        }

        @Test
        @DisplayName("An asset created after the prefix changes to AST takes AST-02: the new prefix, and the counter carries on")
        void assetAfterAPrefixChange_usesTheNewPrefixAndKeepsCounting() throws Exception {
            // Arrange
            // The organization has one asset under the default prefix.
            Tenant tenant = newTenant();
            createAsset(tenant, "first");
            // The admin changes the asset prefix to AST.
            mockMvc.perform(in(tenant, put(keySequences(tenant)), jwtOf(tenant.admin().getUser()),
                    prefixBody("ASSET", "AST"))).andExpect(status().isOk());

            // Act: the admin creates a second asset.
            ResultActions create = postAsAdmin(tenant, ASSETS, assetBody(tenant, "second", null, null));

            // Assert: the asset takes the new prefix with the next number.
            create.andExpect(jsonPath("$.data.key").value("AST-02"));
        }

        @Test
        @DisplayName("A RETIRED asset without a retirement reason is refused with 422 KAZ_VAL_073 and takes no number")
        void retiredAssetWithoutReason_isRefusedAndTakesNoNumber() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act
            // The admin creates a RETIRED asset that does not say why it left scope.
            ResultActions retiredCreate = postAsAdmin(tenant, ASSETS, assetBody(tenant, "old", "RETIRED", null));
            // The admin then creates a valid asset.
            ResultActions validCreate = postAsAdmin(tenant, ASSETS, assetBody(tenant, "new", null, null));

            // Assert
            // The retired asset is refused with 422 KAZ_VAL_073.
            retiredCreate.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_073"));
            // The refused create left no gap, so the valid asset takes KAST-01.
            validCreate.andExpect(jsonPath("$.data.key").value("KAST-01"));
        }

        @Test
        @DisplayName("A member who creates an asset is refused with 403 ORG_SEC_003, because only admins change the ISMS records")
        void memberCreatesAsset_isForbidden() throws Exception {
            // Arrange: a new organization with a member.
            Tenant tenant = newTenant();

            // Act: the member posts an asset.
            ResultActions create = mockMvc.perform(in(tenant, post(ASSETS),
                    jwtOf(tenant.member().getUser()), assetBody(tenant, "x", null, null)));

            // Assert: the create is refused with 403 ORG_SEC_003.
            create.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        }
    }

    @Nested
    @DisplayName("Editing an asset")
    class UpdateAsset {

        @Test
        @DisplayName("An edit of a retired asset without a status keeps it RETIRED with its key, while the name and the retirement reason change")
        void editWithoutStatus_keepsTheStatusAndKey() throws Exception {
            // Arrange
            // The organization has one asset.
            Tenant tenant = newTenant();
            String assetId = createAsset(tenant, "AKS");
            // The admin retires it, which answers the version the next edit must name.
            long retiredVersion = versionIn(mockMvc.perform(in(tenant, put(ASSETS + "/" + assetId),
                    jwtOf(tenant.admin().getUser()), withVersion(assetBody(tenant, "AKS", "RETIRED", "Replaced"), 0))));

            // Act: the admin edits the name and the reason without sending a status.
            ResultActions edit = mockMvc.perform(in(tenant, put(ASSETS + "/" + assetId),
                    jwtOf(tenant.admin().getUser()),
                    withVersion(assetBody(tenant, "AKS cluster", null, "Replaced by AKS 2"), retiredVersion)));

            // Assert: the asset stays RETIRED under KAST-01 with the new name and reason.
            edit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.key").value("KAST-01"))
                    .andExpect(jsonPath("$.data.name").value("AKS cluster"))
                    .andExpect(jsonPath("$.data.status").value("RETIRED"))
                    .andExpect(jsonPath("$.data.retirementReason").value("Replaced by AKS 2"));
        }
    }

    @Nested
    @DisplayName("Listing the assets")
    class ListAssets {

        @Test
        @DisplayName("The key filter matches case ignored and answers the one asset with its linked risk and protecting control")
        void keyFilter_findsTheOneAssetAndCarriesItsRisksAndControls() throws Exception {
            // Arrange
            // The organization has two assets, and a risk sits on the first one.
            Tenant tenant = newTenant();
            String assetId = createAsset(tenant, "AKS");
            createAsset(tenant, "Laptop");
            createRisk(tenant, "Leak", assetId);
            // A control is linked to the first asset through a control edit.
            String controlId = createControl(tenant, "Backups");
            putAsAdmin(tenant, CONTROLS + "/" + controlId, controlUpdateBody("Backups", idArray(assetId), 0))
                    .andExpect(status().isOk());

            // Act: a member lists the assets by the key in lower case.
            ResultActions list = mockMvc.perform(in(tenant, get(ASSETS + "?key=kast-01"),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: only the first asset comes back, with its HIGH risk KRSK-01 and its control.
            list.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].risks[0].key").value("KRSK-01"))
                    .andExpect(jsonPath("$.data[0].risks[0].level").value("HIGH"))
                    .andExpect(jsonPath("$.data[0].controls[0].id").value(controlId));
        }
    }

    @Nested
    @DisplayName("Editing the assets a control protects")
    class UpdateControlAssets {

        @Test
        @DisplayName("A control edit with an empty asset list unlinks every asset, because the list is the full new set")
        void emptyAssetList_unlinksEveryAsset() throws Exception {
            // Arrange
            // The organization has one asset and one control.
            Tenant tenant = newTenant();
            String assetId = createAsset(tenant, "AKS");
            String controlId = createControl(tenant, "Backups");
            // The control protects the asset.
            putAsAdmin(tenant, CONTROLS + "/" + controlId, controlUpdateBody("Backups", idArray(assetId), 0))
                    .andExpect(status().isOk());

            // Act: the admin edits the control with an empty asset list and the version it read.
            ResultActions edit = putAsAdmin(tenant, CONTROLS + "/" + controlId,
                    controlUpdateBody("Backups", "[]", controlVersion(controlId)));

            // Assert
            // The edit succeeds.
            edit.andExpect(status().isOk());
            // No link row of the control is left.
            long linkCount = count("SELECT count(*) FROM kazan.compliance_control_assets WHERE control_id = ?::uuid",
                    controlId);
            assertThat(linkCount).isZero();
        }
    }

    @Nested
    @DisplayName("Deleting an asset")
    class DeleteAsset {

        @Test
        @DisplayName("Deleting an asset a risk sits on is refused with 409 KAZ_STA_026 naming the risk key, and the asset stays")
        void assetWithRisks_isRefusedNamingTheRisksAndKept() throws Exception {
            // Arrange: the organization has one asset with a risk on it.
            Tenant tenant = newTenant();
            String assetId = createAsset(tenant, "AKS");
            createRisk(tenant, "Leak", assetId);

            // Act: the admin deletes the asset.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(ASSETS + "/" + assetId),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert
            // The delete is refused with 409 KAZ_STA_026 naming KRSK-01, the risk to move first.
            deletion.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_026"))
                    .andExpect(jsonPath("$.error.errorValues.riskKeys[0]").value("KRSK-01"));
            // The asset row is still there.
            long assetCount = count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", assetId);
            assertThat(assetCount).isEqualTo(1);
        }

        @Test
        @DisplayName("Deleting an asset without risks removes it together with its control links")
        void assetWithoutRisks_isRemovedWithItsControlLinks() throws Exception {
            // Arrange
            // The organization has one asset and one control.
            Tenant tenant = newTenant();
            String assetId = createAsset(tenant, "AKS");
            String controlId = createControl(tenant, "Backups");
            // The control protects the asset.
            putAsAdmin(tenant, CONTROLS + "/" + controlId, controlUpdateBody("Backups", idArray(assetId), 0))
                    .andExpect(status().isOk());

            // Act: the admin deletes the asset.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(ASSETS + "/" + assetId),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert
            // The delete succeeds.
            deletion.andExpect(status().isOk());
            // The asset row is gone.
            long assetCount = count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", assetId);
            assertThat(assetCount).isZero();
            // No control link points at the removed asset.
            long linkCount = count("SELECT count(*) FROM kazan.compliance_control_assets WHERE asset_id = ?::uuid",
                    assetId);
            assertThat(linkCount).isZero();
        }

        @Test
        @DisplayName("Deleting an unknown asset is answered with 404 KAZ_NOT_027 rather than a silent success")
        void unknownAsset_isNotFound() throws Exception {
            // Arrange: a new organization.
            Tenant tenant = newTenant();

            // Act: the admin deletes an asset ID that does not exist.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(ASSETS + "/" + UUID.randomUUID()),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert: the delete is answered with 404 KAZ_NOT_027.
            deletion.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_027"));
        }
    }

    @Nested
    @DisplayName("Linking an asset to its supplier")
    class AssetSupplier {

        @Test
        @DisplayName("A create stores the Otak supplier it names, and an edit without a supplier clears it")
        void supplierGiven_isStoredAndAnEditWithoutOneClearsIt() throws Exception {
            // Arrange: the organization keeps a supplier in Otak.
            Tenant tenant = newTenant();
            UUID supplierId = insertRelation(tenant, "SUPPLIER", null);

            // Act: the admin creates an asset with the supplier.
            ResultActions create = postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), supplierId));

            // Assert: the asset is stored with the supplier.
            create.andExpect(status().isCreated());
            String assetId = createdId(create);
            assertThat(supplierOf(assetId)).isEqualTo(supplierId);

            // Act: the admin edits the asset without a supplier.
            ResultActions edit = mockMvc.perform(in(tenant, put(ASSETS + "/" + assetId),
                    jwtOf(tenant.admin().getUser()), withVersion(assetBody(tenant, "Office 365", null, null), 0)));

            // Assert: the edit replaced every field, so the asset has no supplier.
            edit.andExpect(status().isOk());
            assertThat(supplierOf(assetId)).isNull();
        }

        @Test
        @DisplayName("A lead of the organization is refused as supplier with 422 KAZ_VAL_110")
        void leadGiven_isRefused() throws Exception {
            // Arrange: the organization keeps a lead in Otak.
            Tenant tenant = newTenant();
            UUID leadId = insertRelation(tenant, "LEAD", "NEW");

            // Act: the admin creates an asset that names the lead as supplier.
            ResultActions create = postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), leadId));

            // Assert: the create is refused with 422 KAZ_VAL_110.
            create.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_110"));
        }

        @Test
        @DisplayName("A supplier of another organization is refused with 422 KAZ_VAL_110, as an unknown one would be")
        void foreignSupplierGiven_isRefused() throws Exception {
            // Arrange: another organization keeps a supplier in Otak.
            Tenant tenant = newTenant();
            UUID foreignSupplierId = insertRelation(newTenant(), "SUPPLIER", null);

            // Act: the admin creates an asset that names the foreign supplier.
            ResultActions create = postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), foreignSupplierId));

            // Assert: the create is refused with 422 KAZ_VAL_110.
            create.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_110"));
        }

        @Test
        @DisplayName("A customer of the organization is refused as supplier with 422 KAZ_VAL_110")
        void customerGiven_isRefused() throws Exception {
            // Arrange: the organization keeps a customer in Otak.
            Tenant tenant = newTenant();
            UUID customerId = insertRelation(tenant, "CUSTOMER", "DIRECT");

            // Act: the admin creates an asset that names the customer as supplier.
            ResultActions create = postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), customerId));

            // Assert: the create is refused with 422 KAZ_VAL_110.
            create.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_110"));
        }

        @Test
        @DisplayName("A supplier ID that matches no relation is refused with 422 KAZ_VAL_110")
        void unknownSupplierGiven_isRefused() throws Exception {
            // Arrange: no relation has this ID.
            Tenant tenant = newTenant();
            UUID unknownSupplierId = UUID.randomUUID();

            // Act: the admin creates an asset that names the unknown supplier.
            ResultActions create = postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), unknownSupplierId));

            // Assert: the create is refused with 422 KAZ_VAL_110.
            create.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_110"));
        }

        @Test
        @DisplayName("An edit that keeps a supplier that became a customer is refused with 422 KAZ_VAL_110 and the asset keeps it")
        void supplierBecameCustomer_editIsRefused() throws Exception {
            // Arrange: an asset names a supplier, which Otak then turns into a customer.
            Tenant tenant = newTenant();
            UUID supplierId = insertRelation(tenant, "SUPPLIER", null);
            ResultActions create = postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), supplierId));
            create.andExpect(status().isCreated());
            String assetId = createdId(create);
            jdbcTemplate.update("UPDATE otak.relations SET type = 'CUSTOMER'::otak_relation_type_enum, "
                    + "stage = 'DIRECT'::otak_pipeline_stage_enum WHERE id = ?", supplierId);

            // Act: the admin edits the asset and sends the same supplier.
            ResultActions edit = mockMvc.perform(in(tenant, put(ASSETS + "/" + assetId),
                    jwtOf(tenant.admin().getUser()),
                    withVersion(withSupplier(assetBody(tenant, "Office 365", null, null), supplierId), 0)));

            // Assert: the edit is refused with 422 KAZ_VAL_110 and the asset keeps its supplier.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_110"));
            assertThat(supplierOf(assetId)).isEqualTo(supplierId);
        }
    }

    @Nested
    @DisplayName("Reading the supplier of an asset")
    class ReadAssetSupplier {

        @Test
        @DisplayName("The list and the detail name the supplier with its Otak name; an asset without one shows null")
        void listAndDetail_nameTheSupplier() throws Exception {
            // Arrange: KAST-01 is provided by Microsoft, KAST-02 names no supplier.
            Tenant tenant = newTenant();
            UUID supplierId = insertRelation(tenant, "SUPPLIER", null);
            String suppliedId = createdId(postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), supplierId)));
            createAsset(tenant, "Laptop");

            // Act: a member reads the list and the detail of the supplied asset.
            ResultActions list = mockMvc.perform(in(tenant, get(ASSETS), jwtOf(tenant.member().getUser()), null));
            ResultActions detail = mockMvc.perform(in(tenant, get(ASSETS + "/" + suppliedId),
                    jwtOf(tenant.member().getUser()), null));

            // Assert
            // The first row names Microsoft, the second shows no supplier.
            list.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].supplier.id").value(supplierId.toString()))
                    .andExpect(jsonPath("$.data[0].supplier.name").value("Microsoft"))
                    .andExpect(jsonPath("$.data[1].supplier").doesNotExist());
            // The detail names Microsoft too.
            detail.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.supplier.id").value(supplierId.toString()))
                    .andExpect(jsonPath("$.data.supplier.name").value("Microsoft"));
        }

        @Test
        @DisplayName("supplierId keeps the assets of that supplier; hasSupplier=false keeps the ones without; hasSupplier=true the ones with")
        void supplierFilters_narrowTheList() throws Exception {
            // Arrange: KAST-01 is provided by Microsoft, KAST-02 by another supplier, KAST-03 names none.
            Tenant tenant = newTenant();
            UUID microsoftId = insertRelation(tenant, "SUPPLIER", null);
            UUID otherSupplierId = insertRelation(tenant, "SUPPLIER", null);
            postAsAdmin(tenant, ASSETS, withSupplier(assetBody(tenant, "Office 365", null, null), microsoftId));
            postAsAdmin(tenant, ASSETS, withSupplier(assetBody(tenant, "Jira", null, null), otherSupplierId));
            createAsset(tenant, "Laptop");

            // Act: a member filters the inventory by supplier.
            ResultActions ofMicrosoft = listAsMember(tenant, "?supplierId=" + microsoftId);
            ResultActions withoutSupplier = listAsMember(tenant, "?hasSupplier=false");
            ResultActions withSupplier = listAsMember(tenant, "?hasSupplier=true");

            // Assert
            // The supplier filter keeps only the Microsoft asset.
            ofMicrosoft.andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].key").value("KAST-01"));
            // hasSupplier=false keeps only the asset without a supplier.
            withoutSupplier.andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].key").value("KAST-03"));
            // hasSupplier=true keeps the two supplied assets.
            withSupplier.andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].key").value("KAST-01"))
                    .andExpect(jsonPath("$.data[1].key").value("KAST-02"));
        }

        @Test
        @DisplayName("A supplier deleted in Otak leaves the asset with no supplier and an unchanged version")
        void deletedSupplier_clearsTheLinkAndKeepsTheVersion() throws Exception {
            // Arrange: an asset provided by a supplier, at the version its create answered.
            Tenant tenant = newTenant();
            UUID supplierId = insertRelation(tenant, "SUPPLIER", null);
            ResultActions create = postAsAdmin(tenant, ASSETS,
                    withSupplier(assetBody(tenant, "Office 365", null, null), supplierId));
            String assetId = createdId(create);
            long versionBefore = Long.parseLong(read(create.andReturn(), "$.data.version"));

            // Act: Otak deletes the supplier, then a member reads the asset.
            jdbcTemplate.update("DELETE FROM otak.relations WHERE id = ?", supplierId);
            ResultActions detail = mockMvc.perform(in(tenant, get(ASSETS + "/" + assetId),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: the asset stays, shows no supplier and keeps its version.
            detail.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.supplier").doesNotExist())
                    .andExpect(jsonPath("$.data.version").value(versionBefore));
        }
    }

    @Nested
    @DisplayName("Listing the suppliers an asset may name")
    class ListSupplierCandidates {

        @Test
        @DisplayName("A member gets every supplier of the organization by name with case ignored, never a lead, a customer or another organization's supplier")
        void member_getsTheSuppliersOfTheOrganizationByName() throws Exception {
            // Arrange: the organization keeps Zebra and atlassian as suppliers, a lead and a customer; another
            // organization keeps a supplier too.
            Tenant tenant = newTenant();
            UUID zebraId = insertRelation(tenant, "SUPPLIER", null, "Zebra");
            UUID atlassianId = insertRelation(tenant, "SUPPLIER", null, "atlassian");
            insertRelation(tenant, "LEAD", "NEW", "Lead");
            insertRelation(tenant, "CUSTOMER", "DIRECT", "Customer");
            insertRelation(newTenant(), "SUPPLIER", null, "Foreign");

            // Act: a member opens the supplier picker.
            ResultActions candidates = mockMvc.perform(in(tenant, get(SUPPLIER_CANDIDATES),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: atlassian then Zebra, since case is ignored, and nothing else.
            candidates.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(2))
                    .andExpect(jsonPath("$.data[0].id").value(atlassianId.toString()))
                    .andExpect(jsonPath("$.data[0].name").value("atlassian"))
                    .andExpect(jsonPath("$.data[1].id").value(zebraId.toString()))
                    .andExpect(jsonPath("$.data[1].name").value("Zebra"));
        }

        @Test
        @DisplayName("An admin with Kazan but without Otak access still gets the suppliers")
        void adminWithoutOtak_getsTheSuppliers() throws Exception {
            // Arrange: only Kazan is granted, and only to the admin; the organization keeps one supplier.
            Tenant tenant = newTenantWithoutGrants();
            jdbcTemplate.update("INSERT INTO shrine.organization_app_grants (organization_id, app, user_id) "
                    + "VALUES (?, 'KAZAN'::shrine_app_grant_app_enum, ?)", tenant.organization().getId(),
                    tenant.admin().getUser().getId());
            UUID supplierId = insertRelation(tenant, "SUPPLIER", null);

            // Act: the admin opens the supplier picker.
            ResultActions candidates = mockMvc.perform(in(tenant, get(SUPPLIER_CANDIDATES),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert: the supplier is offered.
            candidates.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].id").value(supplierId.toString()));
        }

        @Test
        @DisplayName("A guest is refused with 403 ORG_SEC_003")
        void guest_isForbidden() throws Exception {
            // Arrange: a guest of the organization.
            Tenant tenant = newTenant();
            User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST)
                    .getUser();

            // Act: the guest opens the supplier picker.
            ResultActions candidates = mockMvc.perform(in(tenant, get(SUPPLIER_CANDIDATES), jwtOf(guest), null));

            // Assert: the request is refused with 403 ORG_SEC_003.
            candidates.andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        }
    }

    /**
     * Purpose:
     * Inserts an Otak relation of the organization with the given type and pipeline stage.
     *
     * Bigger picture:
     * Otak owns the relations; the asset tests only need one to link to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param tenant the organization
     * @param type SUPPLIER, LEAD or CUSTOMER
     * @param stage the pipeline stage, null for a supplier
     * @return the ID of the relation
     */
    private UUID insertRelation(Tenant tenant, String type, String stage) {
        return insertRelation(tenant, type, stage, "Microsoft");
    }

    /**
     * Purpose:
     * Inserts an Otak relation of the organization with the given type, pipeline stage and name.
     *
     * Bigger picture:
     * The supplier picker sorts by name, so its tests need relations with different names.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param tenant the organization
     * @param type SUPPLIER, LEAD or CUSTOMER
     * @param stage the pipeline stage, null for a supplier
     * @param name the relation name
     * @return the ID of the relation
     */
    private UUID insertRelation(Tenant tenant, String type, String stage, String name) {
        UUID relationId = UUID.randomUUID();
        jdbcTemplate.update("INSERT INTO otak.relations (id, name, type, stage, organization_id) "
                + "VALUES (?, ?, ?::otak_relation_type_enum, ?::otak_pipeline_stage_enum, ?)",
                relationId, name, type, stage, tenant.organization().getId());
        return relationId;
    }

    /**
     * Purpose:
     * Lists the inventory as a member with the given query string.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param tenant the organization
     * @param query the query string, starting with ?
     * @return the response
     * @throws Exception if the request cannot be performed
     */
    private ResultActions listAsMember(Tenant tenant, String query) throws Exception {
        return mockMvc.perform(in(tenant, get(ASSETS + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
    }

    /**
     * Purpose:
     * Adds the supplier to an asset request.
     *
     * Bigger picture:
     * The shared asset body names no supplier, which the other tests rely on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param body a JSON object without a supplierId field
     * @param supplierId the relation ID to send
     * @return the JSON body with the supplier as its last field
     */
    private static String withSupplier(String body, UUID supplierId) {
        int end = body.lastIndexOf('}');
        return body.substring(0, end) + ",\"supplierId\":\"" + supplierId + "\"}";
    }

    /**
     * Purpose:
     * Reads the stored supplier of an asset.
     *
     * Bigger picture:
     * Proves what the database stores, apart from what the responses show.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-19
     * @updated 2026-12-19
     * @param assetId the asset
     * @return the supplier's relation ID, or null
     */
    private UUID supplierOf(String assetId) {
        return jdbcTemplate.queryForObject("SELECT supplier_id FROM kazan.compliance_assets WHERE id = ?",
                UUID.class, UUID.fromString(assetId));
    }
}
