package com.manacommunity.emergency.legacy.repository;

import com.manacommunity.emergency.legacy.entity.SosDispatch;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SosDispatchRepository extends JpaRepository<SosDispatch, Long> {
    List<SosDispatch> findByIncidentId(Long incidentId);
}
