package com.korur.oba.apps.skills.delivery.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.blob.entity.Blob;
import com.korur.oba.apps.skills.delivery.dto.derived.DeliveryBlob;
import com.korur.oba.apps.skills.delivery.dto.derived.DeliveryCurrent;
import com.korur.oba.apps.skills.delivery.dto.response.DeliveryCurrentResponse;
import com.korur.oba.apps.skills.delivery.dto.response.DeliveryProposalResponse;
import com.korur.oba.apps.skills.delivery.dto.response.DeliveryReleaseResponse;
import com.korur.oba.apps.skills.delivery.dto.response.DeliveryRepositoriesResponse;
import com.korur.oba.apps.skills.delivery.dto.response.embedded.DeliveryRepositoryResponse;
import com.korur.oba.apps.skills.release.dto.embedded.ReleaseEntry;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.version.dto.embedded.DeliveredFile;
import com.korur.oba.apps.skills.version.dto.embedded.RebaseConflict;
import com.korur.oba.apps.skills.version.dto.request.ProposalFileRequest;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.apps.skills.version.enums.FileChange;

/**
 * Maps releases and blobs to what the CLI receives. The release may be null in the current
 * response, while a repository has none yet.
 */
@Mapper(componentModel = "spring")
public interface DeliveryMapper {

    @Mapping(target = "repositoryId", source = "repositoryId")
    @Mapping(target = "releaseId", source = "release.id")
    @Mapping(target = "number", source = "release.number")
    @Mapping(target = "manifestSha256", source = "release.manifestSha256")
    DeliveryCurrentResponse toCurrentResponse(UUID repositoryId, Release release);

    DeliveryCurrent toCurrent(DeliveryCurrentResponse response, String etag);

    DeliveryRepositoryResponse toRepositoryResponse(RepositoryResponse repository);

    DeliveryRepositoriesResponse toRepositoriesResponse(UUID organizationId, List<DeliveryRepositoryResponse> repositories);

    @Mapping(target = "releaseId", source = "release.id")
    @Mapping(target = "repositoryId", source = "release.repositoryId")
    @Mapping(target = "number", source = "release.number")
    @Mapping(target = "manifest", source = "signedManifest")
    @Mapping(target = "manifestSha256", source = "release.manifestSha256")
    @Mapping(target = "signature", source = "release.signature")
    @Mapping(target = "keyId", source = "release.keyId")
    DeliveryReleaseResponse toReleaseResponse(Release release, String signedManifest);

    DeliveryBlob toBlob(Blob blob);

    @Mapping(target = "proposalId", source = "version.id")
    @Mapping(target = "number", source = "version.number")
    @Mapping(target = "status", source = "version.status")
    @Mapping(target = "packId", source = "version.packId")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "baseVersionId", source = "version.baseVersionId")
    @Mapping(target = "releaseNumber", source = "releaseNumber")
    @Mapping(target = "executableChange", source = "version.executableChange")
    @Mapping(target = "reviewUrl", source = "reviewUrl")
    DeliveryProposalResponse toProposalResponse(VersionResponse version, String name, Integer releaseNumber,
                                                String reviewUrl);

    @Mapping(target = "symlinkTarget", source = "target")
    DeliveredFile toDeliveredFile(ReleaseEntry entry);

    /** The state of a stored file, the base of a proposed path the release renders rather than delivers as stored. */
    DeliveredFile toDeliveredFile(RenderedFile file);

    /**
     * A proposed file at the path its pack stores it at, which differs from the delivered path only
     * for a mounted pack's AGENTS.md.
     */
    @Mapping(target = "path", source = "storedPath")
    ProposalFileRequest toStoredFile(ProposalFileRequest file, String storedPath);

    /** A proposed path a parent of the named pack changed since the release the checkout holds. */
    RebaseConflict toConflict(String path, FileChange draftChange, FileChange currentChange);
}
