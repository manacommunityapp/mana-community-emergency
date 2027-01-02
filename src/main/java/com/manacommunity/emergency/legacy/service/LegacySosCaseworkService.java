package com.manacommunity.emergency.legacy.service;

import com.manacommunity.common.exception.InvalidInputException;
import com.manacommunity.common.exception.ResourceNotFoundException;
import com.manacommunity.common.exception.UnauthorizedActionException;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.emergency.legacy.dto.LegacySosDtos.SosIncidentResponse;
import com.manacommunity.emergency.legacy.entity.SosIncident;
import com.manacommunity.emergency.legacy.entity.SosIncidentNote;
import com.manacommunity.emergency.legacy.repository.SosIncidentNoteRepository;
import com.manacommunity.emergency.legacy.repository.SosIncidentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

@Service("legacySosCaseworkService")
@RequiredArgsConstructor
public class LegacySosCaseworkService {

    private static final int MAX_ETA_MINUTES = 240;

    private final SosIncidentRepository incidents;
    private final SosIncidentNoteRepository notes;

    public record NoteView(Long id, String author, String note, LocalDateTime createdAt) {}

    @Transactional
    public SosIncidentResponse setArrivalEstimate(AppUser responder, Long incidentId, int minutes) {
        if (!isResponder(responder)) {
            throw new UnauthorizedActionException("Only responders can set an arrival estimate");
        }
        if (minutes < 0 || minutes > MAX_ETA_MINUTES) {
            throw new InvalidInputException("The arrival estimate must be between 0 and " + MAX_ETA_MINUTES + " minutes.");
        }
        SosIncident incident = inOwnSociety(responder, incidentId);
        incident.setEtaMinutes(minutes);
        incidents.save(incident);
        save(incidentId, responder, "Arrival expected in " + minutes + " minutes");
        return SosIncidentResponse.from(incident);
    }

    @Transactional(readOnly = true)
    public List<NoteView> notes(AppUser user, Long incidentId) {
        visibleTo(user, incidentId);
        return notes.findByIncidentIdOrderByCreatedAtAsc(incidentId).stream().map(LegacySosCaseworkService::view).toList();
    }

    @Transactional
    public NoteView addNote(AppUser user, Long incidentId, String text) {
        visibleTo(user, incidentId);
        if (text == null || text.isBlank()) {
            throw new InvalidInputException("The note is empty.");
        }
        return view(save(incidentId, user, text.trim()));
    }

    private static boolean isResponder(AppUser user) {
        return user != null && Stream.of("ADMIN", "SUPER_ADMIN", "COMMUNITY_ADMIN", "ESTATE_MANAGER",
                "FACILITY_MANAGER", "FACILITY_ADMIN", "GUARD", "SECURITY", "SECURITY_GUARD", "SECURITY_STAFF", "STAFF")
                .anyMatch(user::hasRole);
    }

    private SosIncidentNote save(Long incidentId, AppUser author, String text) {
        return notes.save(SosIncidentNote.builder()
                .incidentId(incidentId)
                .authorName(author.getFullName())
                .note(text.length() > 1000 ? text.substring(0, 1000) : text)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private SosIncident visibleTo(AppUser user, Long incidentId) {
        SosIncident incident = inOwnSociety(user, incidentId);
        if (!isResponder(user) && (incident.getResident() == null || !incident.getResident().getId().equals(user.getId()))) {
            throw new ResourceNotFoundException("SosIncident", incidentId);
        }
        return incident;
    }

    private SosIncident inOwnSociety(AppUser user, Long incidentId) {
        Long communityId = user != null && user.getCommunity() != null ? user.getCommunity().getId() : null;
        return incidents.findById(incidentId)
                .filter(i -> i.getCommunity() != null && communityId != null && communityId.equals(i.getCommunity().getId()))
                .orElseThrow(() -> new ResourceNotFoundException("SosIncident", incidentId));
    }

    private static NoteView view(SosIncidentNote n) {
        return new NoteView(n.getId(), n.getAuthorName(), n.getNote(), n.getCreatedAt());
    }
}
