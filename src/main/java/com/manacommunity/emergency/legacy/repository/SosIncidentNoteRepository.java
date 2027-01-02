package com.manacommunity.emergency.legacy.repository;

import com.manacommunity.emergency.legacy.entity.SosIncidentNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SosIncidentNoteRepository extends JpaRepository<SosIncidentNote, Long> {
    List<SosIncidentNote> findByIncidentIdOrderByCreatedAtAsc(Long incidentId);
}
