package com.manacommunity.emergency.legacy.service;

import com.manacommunity.common.exception.ResourceNotFoundException;
import com.manacommunity.common.model.Community;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.emergency.legacy.dto.LegacySosDtos.*;
import com.manacommunity.emergency.legacy.engine.LegacyGateLockdownEngine;
import com.manacommunity.emergency.legacy.engine.LegacySosSlaEngine;
import com.manacommunity.emergency.legacy.entity.GateLockdownLog;
import com.manacommunity.emergency.legacy.entity.GateLockdownLog.LockdownDirective;
import com.manacommunity.emergency.legacy.entity.SosDispatch;
import com.manacommunity.emergency.legacy.entity.SosIncident;
import com.manacommunity.emergency.legacy.entity.SosIncident.EmergencyType;
import com.manacommunity.emergency.legacy.entity.SosIncident.IncidentStatus;
import com.manacommunity.emergency.legacy.entity.SosIncident.Severity;
import com.manacommunity.emergency.legacy.repository.GateLockdownLogRepository;
import com.manacommunity.emergency.legacy.repository.SosDispatchRepository;
import com.manacommunity.emergency.legacy.repository.SosIncidentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Stream;

@Service("legacySosIncidentService")
@RequiredArgsConstructor
@Slf4j
public class LegacySosIncidentService {

    private final SosIncidentRepository incidentRepository;
    private final SosDispatchRepository dispatchRepository;
    private final GateLockdownLogRepository lockdownLogRepository;
    private final LegacySosSlaEngine slaEngine;
    private final LegacyGateLockdownEngine lockdownEngine;

    @Autowired(required = false)
    private SimpMessagingTemplate messagingTemplate;

    @Transactional
    public SosIncidentResponse triggerSos(AppUser resident, SosTriggerRequest request) {
        Community community = resident.getCommunity();
        EmergencyType type = request.emergencyType() != null ? request.emergencyType() : EmergencyType.GENERAL_PANIC;
        Severity severity = request.severity() != null ? request.severity() : Severity.CRITICAL;

        int targetSlaSeconds = slaEngine.getTargetResponseSeconds(severity);
        LockdownDirective autoDirective = lockdownEngine.evaluateDirective(type);
        boolean shouldLockdown = Boolean.TRUE.equals(request.triggerGateLockdown())
                || autoDirective == LockdownDirective.LOCKDOWN_CLOSE_ALL
                || autoDirective == LockdownDirective.EVACUATION_OPEN_ALL;

        SosIncident incident = incidentRepository.save(SosIncident.builder()
                .community(community)
                .resident(resident)
                .flatNumber(request.flatNumber())
                .buildingBlock(request.buildingBlock())
                .emergencyType(type)
                .severity(severity)
                .status(IncidentStatus.TRIGGERED)
                .latitude(request.latitude())
                .longitude(request.longitude())
                .locationDetails(request.locationDetails())
                .notes(request.notes())
                .lockdownInitiated(shouldLockdown)
                .slaTargetSeconds(targetSlaSeconds)
                .triggeredAt(LocalDateTime.now())
                .build());

        if (shouldLockdown) {
            lockdownLogRepository.save(GateLockdownLog.builder()
                    .community(community)
                    .incident(incident)
                    .directive(autoDirective != LockdownDirective.NORMAL_RESTORE ? autoDirective : LockdownDirective.LOCKDOWN_CLOSE_ALL)
                    .reason("Automated trigger from " + type + " emergency SOS #" + incident.getId())
                    .initiatedBy(resident)
                    .createdAt(LocalDateTime.now())
                    .build());
        }

        if (community != null) {
            broadcastEmergencyAlert(community.getId(), incident);
        }
        return SosIncidentResponse.from(incident);
    }

    @Transactional
    public SosIncidentResponse escalateSos(AppUser actor, Long incidentId) {
        SosIncident incident = incidentRepository.findById(incidentId)
                .filter(i -> actor.getCommunity() != null && i.getCommunity() != null
                        && actor.getCommunity().getId().equals(i.getCommunity().getId()))
                .orElseThrow(() -> new ResourceNotFoundException("SosIncident", incidentId));
        broadcastEmergencyAlert(incident.getCommunity().getId(), incident);
        return SosIncidentResponse.from(incident);
    }

    @Transactional
    public SosIncidentResponse acknowledgeSos(AppUser guard, Long incidentId) {
        SosIncident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("SosIncident", incidentId));
        requireSameSociety(guard, incident);
        if (incident.getStatus() == IncidentStatus.TRIGGERED) {
            incident.setStatus(IncidentStatus.ACKNOWLEDGED);
            incident.setAcknowledgedAt(LocalDateTime.now());
            incident = incidentRepository.save(incident);
            if (incident.getCommunity() != null) {
                broadcastEmergencyAlert(incident.getCommunity().getId(), incident);
            }
        }
        return SosIncidentResponse.from(incident);
    }

    @Transactional
    public SosIncidentResponse dispatchGuard(Long incidentId, AppUser guard, String notes) {
        SosIncident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("SosIncident", incidentId));
        requireSameSociety(guard, incident);

        dispatchRepository.save(SosDispatch.builder()
                .incident(incident)
                .guard(guard)
                .dispatchedAt(LocalDateTime.now())
                .guardNotes(notes)
                .build());

        incident.setStatus(IncidentStatus.DISPATCHED);
        if (incident.getAcknowledgedAt() == null) {
            incident.setAcknowledgedAt(LocalDateTime.now());
        }
        incident = incidentRepository.save(incident);
        if (incident.getCommunity() != null) {
            broadcastEmergencyAlert(incident.getCommunity().getId(), incident);
        }
        return SosIncidentResponse.from(incident);
    }

    @Transactional
    public SosIncidentResponse recordGuardArrival(AppUser guard, Long incidentId, String notes) {
        SosIncident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("SosIncident", incidentId));
        requireSameSociety(guard, incident);

        LocalDateTime arrivedAt = LocalDateTime.now();
        incident.setArrivedAt(arrivedAt);
        incident.setStatus(IncidentStatus.ON_SITE);

        var slaResult = slaEngine.evaluateResponseSla(incident.getTriggeredAt(), arrivedAt, incident.getSlaTargetSeconds());
        dispatchRepository.findByIncidentId(incidentId).stream()
                .filter(d -> d.getGuard().getId().equals(guard.getId()))
                .findFirst()
                .ifPresent(d -> {
                    d.setArrivedAt(arrivedAt);
                    d.setResponseDurationSeconds(slaResult.elapsedSeconds());
                    d.setSlaBreached(slaResult.isBreached());
                    if (notes != null) d.setGuardNotes(notes);
                    dispatchRepository.save(d);
                });

        incident = incidentRepository.save(incident);
        if (incident.getCommunity() != null) {
            broadcastEmergencyAlert(incident.getCommunity().getId(), incident);
        }
        return SosIncidentResponse.from(incident);
    }

    @Transactional
    public SosIncidentResponse resolveSos(AppUser resolver, Long incidentId, SosResolveRequest request) {
        SosIncident incident = incidentRepository.findById(incidentId)
                .orElseThrow(() -> new ResourceNotFoundException("SosIncident", incidentId));
        requireSameSociety(resolver, incident);
        boolean staff = Stream.of("ADMIN", "SUPER_ADMIN", "COMMUNITY_ADMIN", "ESTATE_MANAGER",
                "FACILITY_MANAGER", "FACILITY_ADMIN", "GUARD", "SECURITY", "STAFF")
                .anyMatch(resolver::hasRole);
        boolean raisedIt = incident.getResident() != null && incident.getResident().getId().equals(resolver.getId());
        if (!staff && !raisedIt) {
            throw new AccessDeniedException("Only security staff or the person who raised this SOS can close it.");
        }
        IncidentStatus target = request.status() != null ? request.status() : IncidentStatus.RESOLVED;
        if (!staff) {
            if (target != IncidentStatus.RESOLVED && target != IncidentStatus.FALSE_ALARM) {
                throw new IllegalArgumentException("You can mark your SOS resolved or a false alarm.");
            }
            request = new SosResolveRequest(target, request.resolutionNotes(), false);
        }

        incident.setStatus(target);
        incident.setResolvedAt(LocalDateTime.now());
        incident.setResolutionNotes(request.resolutionNotes());
        incident.setResolvedBy(resolver);

        if (Boolean.TRUE.equals(request.restoreGatesToNormal()) && incident.isLockdownInitiated()) {
            lockdownLogRepository.save(GateLockdownLog.builder()
                    .community(incident.getCommunity())
                    .incident(incident)
                    .directive(LockdownDirective.NORMAL_RESTORE)
                    .reason("Restoration following resolution of SOS #" + incidentId)
                    .initiatedBy(resolver)
                    .createdAt(LocalDateTime.now())
                    .build());
            incident.setLockdownInitiated(false);
        }

        incident = incidentRepository.save(incident);
        if (incident.getCommunity() != null) {
            broadcastEmergencyAlert(incident.getCommunity().getId(), incident);
        }
        return SosIncidentResponse.from(incident);
    }

    @Transactional
    public GateLockdownLog executeGateLockdown(AppUser user, GateLockdownRequest request) {
        SosIncident incident = request.incidentId() != null
                ? incidentRepository.findById(request.incidentId()).orElse(null)
                : null;
        return lockdownLogRepository.save(GateLockdownLog.builder()
                .community(user.getCommunity())
                .incident(incident)
                .directive(request.directive())
                .affectedGates(request.affectedGates() != null ? request.affectedGates() : "ALL_GATES")
                .reason(request.reason())
                .initiatedBy(user)
                .createdAt(LocalDateTime.now())
                .build());
    }

    @Transactional(readOnly = true)
    public List<SosIncidentResponse> getActiveIncidents(Long communityId) {
        List<IncidentStatus> active = List.of(
                IncidentStatus.TRIGGERED, IncidentStatus.ACKNOWLEDGED,
                IncidentStatus.DISPATCHED, IncidentStatus.ON_SITE
        );
        return incidentRepository.findByCommunityIdAndStatusInOrderByTriggeredAtDesc(communityId, active)
                .stream()
                .map(SosIncidentResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<SosIncidentResponse> getIncidentHistory(Long communityId, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by("triggeredAt").descending());
        return incidentRepository.findByCommunityIdOrderByTriggeredAtDesc(communityId, pageable)
                .map(SosIncidentResponse::from);
    }

    @Transactional(readOnly = true)
    public List<SosIncidentResponse> getMyIncidents(Long residentId) {
        return incidentRepository.findByResidentIdOrderByTriggeredAtDesc(residentId)
                .stream()
                .map(SosIncidentResponse::from)
                .toList();
    }

    private void broadcastEmergencyAlert(Long communityId, SosIncident incident) {
        if (messagingTemplate == null) return;
        try {
            String location = (incident.getBuildingBlock() != null ? incident.getBuildingBlock() + " - " : "") +
                    (incident.getFlatNumber() != null ? "Flat " + incident.getFlatNumber()
                            : (incident.getLocationDetails() != null ? incident.getLocationDetails() : "Campus"));
            SosBroadcastAlert alert = new SosBroadcastAlert(
                    incident.getId(),
                    incident.getEmergencyType().name(),
                    incident.getSeverity().name(),
                    incident.getResident() != null ? incident.getResident().getFullName() : null,
                    incident.getResident() != null ? incident.getResident().getPhone() : null,
                    location,
                    incident.getStatus().name(),
                    incident.isLockdownInitiated(),
                    incident.getTriggeredAt()
            );
            messagingTemplate.convertAndSend("/topic/community/" + communityId + "/emergency/sos", alert);
        } catch (Exception ex) {
            log.warn("Could not broadcast SOS WebSocket alert: {}", ex.getMessage());
        }
    }

    private static void requireSameSociety(AppUser actor, SosIncident incident) {
        if (actor.getCommunity() != null && incident.getCommunity() != null
                && !actor.getCommunity().getId().equals(incident.getCommunity().getId())) {
            throw new ResourceNotFoundException("SosIncident", incident.getId());
        }
    }
}
