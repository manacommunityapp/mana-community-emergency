package com.manacommunity.emergency.legacy.repository;

import com.manacommunity.emergency.legacy.entity.GateLockdownLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GateLockdownLogRepository extends JpaRepository<GateLockdownLog, Long> {
}
