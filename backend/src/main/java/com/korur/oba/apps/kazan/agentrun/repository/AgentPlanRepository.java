package com.korur.oba.apps.kazan.agentrun.repository;

// 1. Framework-level
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.entity.AgentPlan;

/**
 * Repository interface for AgentPlan entity database operations.
 */
@Repository
public interface AgentPlanRepository extends JpaRepository<AgentPlan, UUID> {
}
