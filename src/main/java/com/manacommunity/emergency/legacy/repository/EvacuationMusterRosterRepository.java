package com.manacommunity.emergency.legacy.repository;

import com.manacommunity.emergency.legacy.entity.EvacuationMusterRoster;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EvacuationMusterRosterRepository extends JpaRepository<EvacuationMusterRoster, Long> {
    List<EvacuationMusterRoster> findByBroadcastIdOrderByPersonCategoryAscFlatNumberAsc(Long broadcastId);
}
