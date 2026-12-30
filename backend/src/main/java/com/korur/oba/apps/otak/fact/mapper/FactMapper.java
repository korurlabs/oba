package com.korur.oba.apps.otak.fact.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.otak.fact.constant.service.FactServiceLogConstant;
import com.korur.oba.apps.otak.fact.dto.request.FactCreateRequest;
import com.korur.oba.apps.otak.fact.dto.response.FactListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactPersonResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionListResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionPublicResponse;
import com.korur.oba.apps.otak.fact.dto.response.FactVersionResponse;
import com.korur.oba.apps.otak.fact.entity.Fact;
import com.korur.oba.apps.otak.fact.entity.FactVersion;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.mapper.UserFullNameMapper;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Maps a version of a fact from its request, to its full response and to its response for public content, and a page of
 * facts to the list a member reads, with the versions of each fact and the people behind them.
 *
 * Bigger picture:
 * Values are copied as they are, so a person approves exactly what was proposed. What the request may not decide,
 * such as the version number and the status, is left to the service. The response for public content leaves the source
 * out, as the source of a public fact can still be internal. Only the list names people, because agents read the other
 * responses.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-27
 * @updated 2026-12-30
 */
@Component
@RequiredArgsConstructor
public class FactMapper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(FactMapper.class);

    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Builds an unsaved version. The service sets its fact, version number, status and proposer.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactVersion toEntity(UUID organizationId, FactCreateRequest request) {
        return FactVersion.builder()
                .organizationId(organizationId)
                .text(request.text())
                .source(request.source())
                .endDate(request.endDate())
                .visibility(request.visibility())
                .ownerUserId(request.ownerUserId())
                .build();
    }

    /**
     * Maps a version to its response, with the key of its fact. Called inside a transaction, as the fact loads lazily.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactVersionResponse toVersionResponse(FactVersion version) {
        return FactVersionResponse.builder()
                .id(version.getId())
                .key(version.getFact().getKey())
                .versionNumber(version.getVersionNumber())
                .text(version.getText())
                .source(version.getSource())
                .endDate(version.getEndDate())
                .visibility(version.getVisibility())
                .status(version.getStatus())
                .createdAt(version.getCreatedAt())
                .build();
    }

    /**
     * Maps a version to its response for public content, with the key of its fact. The source is left out, as it can be
     * internal. Called inside a transaction, as the fact loads lazily.
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-27
     */
    public FactVersionPublicResponse toVersionPublicResponse(FactVersion version) {
        return FactVersionPublicResponse.builder()
                .id(version.getId())
                .key(version.getFact().getKey())
                .versionNumber(version.getVersionNumber())
                .text(version.getText())
                .endDate(version.getEndDate())
                .visibility(version.getVisibility())
                .status(version.getStatus())
                .createdAt(version.getCreatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps the facts of a page to the list, in the given order, each with its versions and the people behind them.
     *
     * Bigger picture:
     * The versions are an argument, because {@link Fact} does not hold them. The caller names the organization, because
     * an empty page has no fact to read it from. All people of the page are read in one lookup, however many versions
     * it holds. A person or agent who left keeps the stored name and kind; an id without a user keeps only the id.
     * Called inside a transaction, so the people are read in the same state as the facts.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param organizationId     the organization the facts belong to
     * @param facts              the facts of the page, in the order to keep; may be empty
     * @param versionsOfEachFact the versions by fact id, in the order to keep; a fact without an entry has none
     * @return one response per fact, in the same order
     */
    public List<FactListResponse> toListResponses(UUID organizationId, List<Fact> facts,
                                                  Map<UUID, List<FactVersion>> versionsOfEachFact) {
        // Record the start with the number only; a key, text or source does not belong in a log.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.MAPPING_FACTS, facts.size());
        // One person can stand behind many versions, so each is looked up only once.
        Set<UUID> people = selectPeople(versionsOfEachFact);
        // Read who all of them are together, those who left included.
        Map<UUID, FactPersonResponse> knownPeople = findPeople(organizationId, people);
        // Put together what the member sees: each fact with its history and the people behind it.
        List<FactListResponse> factList = buildFactList(facts, versionsOfEachFact, knownPeople);
        // Record the outcome.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.FACTS_MAPPED,
                factList.size(), people.size());
        return factList;
    }

    // Everyone who looks after, proposed, approved or retired a version of the page, each once.
    private Set<UUID> selectPeople(Map<UUID, List<FactVersion>> versionsOfEachFact) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.SELECTING_PEOPLE_OF_FACTS,
                versionsOfEachFact.size());
        Set<UUID> people = new LinkedHashSet<>();
        // Look at the history of every fact.
        for (List<FactVersion> versions : versionsOfEachFact.values()) {
            // Note the four people a version can name.
            for (FactVersion version : versions) {
                people.add(version.getOwnerUserId());
                people.add(version.getProposedByUserId());
                people.add(version.getApprovedByUserId());
                people.add(version.getRetiredByUserId());
            }
        }
        // A decision not taken yet, or a user removed from the database, leaves an empty id with nobody to look up.
        people.remove(null);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.PEOPLE_OF_FACTS_SELECTED,
                people.size());
        return people;
    }

    // Who each person is, by user id. Every id has an entry; without a user it holds only the id.
    private Map<UUID, FactPersonResponse> findPeople(UUID organizationId, Set<UUID> people) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.FINDING_PEOPLE_OF_FACTS,
                people.size());
        Map<UUID, FactPersonResponse> knownPeople = new HashMap<>();
        // Without people there is nobody to read, so the database is not asked.
        if (people.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.PEOPLE_OF_FACTS_FOUND, 0, 0);
            return knownPeople;
        }
        // Start everyone with only their id, so a person who is not found still shows that somebody acted.
        for (UUID personId : people) {
            knownPeople.put(personId, FactPersonResponse.builder().id(personId).build());
        }

        List<User> users = userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, people);
        // Add the name and kind of everyone who was found.
        for (User user : users) {
            String name = null;
            UserProfile profile = user.getProfile();
            // The profile is null when none of its columns holds a value; that person has no name.
            if (profile != null) {
                // No email is passed on, because every member reads the list.
                name = UserFullNameMapper.fullNameOf(profile.getFirstName(), profile.getLastName(), null);
            }
            knownPeople.put(user.getId(), FactPersonResponse.builder()
                    .id(user.getId())
                    .name(name)
                    .kind(user.getKind())
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.PEOPLE_OF_FACTS_FOUND,
                people.size(), users.size());
        return knownPeople;
    }

    // One response per fact with its own history, both in the given order. An empty user id gives no person.
    private List<FactListResponse> buildFactList(List<Fact> facts, Map<UUID, List<FactVersion>> versionsOfEachFact,
                                                 Map<UUID, FactPersonResponse> knownPeople) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.BUILDING_FACT_LIST, facts.size());
        List<FactListResponse> factList = new ArrayList<>();
        // Go through the facts in page order, because the histories are not kept in any order of facts.
        for (Fact fact : facts) {
            List<FactVersionListResponse> versionResponses = new ArrayList<>();
            // Describe every version of the fact; a fact without versions is shown with an empty history.
            for (FactVersion version : versionsOfEachFact.getOrDefault(fact.getId(), List.of())) {
                versionResponses.add(FactVersionListResponse.builder()
                        .id(version.getId())
                        .key(fact.getKey())
                        .versionNumber(version.getVersionNumber())
                        .text(version.getText())
                        .source(version.getSource())
                        .endDate(version.getEndDate())
                        .visibility(version.getVisibility())
                        .status(version.getStatus())
                        .createdAt(version.getCreatedAt())
                        .owner(knownPeople.get(version.getOwnerUserId()))
                        .proposedBy(knownPeople.get(version.getProposedByUserId()))
                        .approvedBy(knownPeople.get(version.getApprovedByUserId()))
                        .approvedAt(version.getApprovedAt())
                        .retiredBy(knownPeople.get(version.getRetiredByUserId()))
                        .retiredAt(version.getRetiredAt())
                        .build());
            }
            factList.add(FactListResponse.builder()
                    .id(fact.getId())
                    .key(fact.getKey())
                    .versions(versionResponses)
                    .build());
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, FactServiceLogConstant.FACT_LIST_BUILT, factList.size());
        return factList;
    }
}
