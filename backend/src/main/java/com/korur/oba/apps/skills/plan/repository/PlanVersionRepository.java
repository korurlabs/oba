package com.korur.oba.apps.skills.plan.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.plan.entity.PlanVersion;

@Repository
public interface PlanVersionRepository extends JpaRepository<PlanVersion, UUID>, JpaSpecificationExecutor<PlanVersion> {

    Optional<PlanVersion> findByPlanIdAndNumber(UUID planId, int number);

    /** A version by its id, only when it belongs to the plan, so an id of another plan's version is not found. */
    Optional<PlanVersion> findByIdAndPlanId(UUID id, UUID planId);

    /** The latest version of a plan, whose hash decides whether a new capture adds a version. */
    Optional<PlanVersion> findFirstByPlanIdOrderByNumberDesc(UUID planId);

    List<PlanVersion> findByPlanIdOrderByNumberAsc(UUID planId);
}
