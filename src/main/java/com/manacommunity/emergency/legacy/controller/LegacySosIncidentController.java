package com.manacommunity.emergency.legacy.controller;

import com.manacommunity.common.exception.InvalidInputException;
import com.manacommunity.common.exception.UnauthorizedActionException;
import com.manacommunity.common.security.TenantAccessGuard;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.repository.AppUserRepository;
import com.manacommunity.common.user.security.UserPrincipal;
import com.manacommunity.emergency.legacy.dto.LegacySosDtos.*;
import com.manacommunity.emergency.legacy.entity.GateLockdownLog;
import com.manacommunity.emergency.legacy.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController("legacySosIncidentController")
@RequestMapping({"/api/emergency", "/api/v1/emergency"})
@PreAuthorize("isAuthenticated()")
@RequiredArgsConstructor
public class LegacySosIncidentController {

    private final LegacySosIncidentService sosService;
    private final LegacyCompactSosAndEvacuationService compactEvacService;
    private final LegacyEmergencyBroadcastService broadcastService;
    private final LegacyEmergencyContactDirectory contactDirectory;
    private final LegacySosCaseworkService casework;
    private final AppUserRepository userRepository;

    @PostMapping("/broadcast")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<?> broadcast(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal UserPrincipal principal) {
        AppUser user = resolveUser(principal);
        Long requested = req.containsKey("communityId") && req.get("communityId") != null
                ? Long.valueOf(req.get("communityId").toString()) : null;
        Long communityId = resolveCommunityId(principal, user, requested);
        List<String> channels = req.get("channels") instanceof List<?> list
                ? list.stream().map(String::valueOf).toList() : List.of();
        return ResponseEntity.ok(broadcastService.broadcast(user, communityId,
                text(req, "message"), text(req, "severity"), channels));
    }

    @PostMapping({"/sos/trigger", "/sos"})
    public ResponseEntity<SosIncidentResponse> triggerSos(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody SosTriggerRequest request) {
        return ResponseEntity.ok(sosService.triggerSos(resolveUser(principal), request));
    }

    @PostMapping("/sos/{id}/acknowledge")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<SosIncidentResponse> acknowledgeSos(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id) {
        return ResponseEntity.ok(sosService.acknowledgeSos(resolveUser(principal), id));
    }

    @PostMapping("/sos/{id}/dispatch")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<SosIncidentResponse> dispatchGuard(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @RequestParam(required = false) String notes) {
        return ResponseEntity.ok(sosService.dispatchGuard(id, resolveUser(principal), notes));
    }

    @PostMapping("/sos/{id}/arrived")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<SosIncidentResponse> recordArrival(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @RequestParam(required = false) String notes) {
        return ResponseEntity.ok(sosService.recordGuardArrival(resolveUser(principal), id, notes));
    }

    @PostMapping("/sos/{id}/resolve")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<SosIncidentResponse> resolveSos(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @RequestBody SosResolveRequest request) {
        return ResponseEntity.ok(sosService.resolveSos(resolveUser(principal), id, request));
    }

    @GetMapping({"/sos/active", "/active"})
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<List<SosIncidentResponse>> getActiveIncidents(
            @AuthenticationPrincipal UserPrincipal principal) {
        Long communityId = resolveCommunityId(principal, resolveUser(principal), null);
        return ResponseEntity.ok(sosService.getActiveIncidents(communityId));
    }

    @GetMapping("/sos/my")
    public ResponseEntity<List<SosIncidentResponse>> getMyIncidents(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sosService.getMyIncidents(resolveUser(principal).getId()));
    }

    @GetMapping("/sos/history")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<Page<SosIncidentResponse>> getIncidentHistory(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Long communityId = resolveCommunityId(principal, resolveUser(principal), null);
        return ResponseEntity.ok(sosService.getIncidentHistory(communityId, page, size));
    }

    @GetMapping("/contacts")
    public ResponseEntity<List<LegacyEmergencyContactDirectory.Contact>> getEmergencyContacts(
            @AuthenticationPrincipal UserPrincipal principal) {
        Long communityId = resolveCommunityId(principal, resolveUser(principal), null);
        return ResponseEntity.ok(contactDirectory.forCommunity(communityId));
    }

    @GetMapping("/sos/{id}/updates")
    public ResponseEntity<List<LegacySosCaseworkService.NoteView>> getUpdates(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id) {
        return ResponseEntity.ok(casework.notes(resolveUser(principal), id));
    }

    @PostMapping("/sos/{id}/updates")
    public ResponseEntity<LegacySosCaseworkService.NoteView> addUpdate(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(casework.addNote(resolveUser(principal), id, body.get("note")));
    }

    @PostMapping("/sos/{id}/escalate")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<Map<String, Object>> escalateSos(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        sosService.escalateSos(resolveUser(principal), id);
        return ResponseEntity.ok(Map.of("id", id, "status", "ESCALATED",
                "escalatedAt", java.time.LocalDateTime.now().toString()));
    }

    @PostMapping("/sos/{id}/eta")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<SosIncidentResponse> updateEta(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        Object eta = body.get("etaMinutes") != null ? body.get("etaMinutes") : body.get("eta");
        if (eta == null) {
            throw new InvalidInputException("etaMinutes is required.");
        }
        return ResponseEntity.ok(casework.setArrivalEstimate(
                resolveUser(principal), id, Integer.parseInt(eta.toString().trim())));
    }

    @PostMapping("/sos/{id}/on-scene")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<SosIncidentResponse> recordOnScene(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @RequestParam(required = false) String notes) {
        return ResponseEntity.ok(sosService.recordGuardArrival(resolveUser(principal), id, notes));
    }

    @PostMapping("/lockdown")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY')")
    public ResponseEntity<GateLockdownLog> executeGateLockdown(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody GateLockdownRequest request) {
        return ResponseEntity.ok(sosService.executeGateLockdown(resolveUser(principal), request));
    }

    @PostMapping("/sos/compact")
    public ResponseEntity<LegacyCompactSosAndEvacuationService.CompactSosIngestResult> ingestCompactSos(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody Map<String, Object> body) {
        AppUser user = resolveUser(principal);
        String rawFrame = String.valueOf(body.get("rawFrame"));
        String ingestChannel = body.getOrDefault("ingestChannel", "COMPACT_2G").toString();
        Long nearestGuardId = body.containsKey("nearestGuardId") && body.get("nearestGuardId") != null
                ? Long.valueOf(body.get("nearestGuardId").toString()) : null;
        return ResponseEntity.ok(compactEvacService.ingestCompactSos(
                rawFrame, ingestChannel, user, user.getCommunity(), nearestGuardId));
    }

    @PostMapping("/evacuation/broadcast")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<LegacyCompactSosAndEvacuationService.EvacuationDispatchResult> triggerTowerEvacuation(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody Map<String, Object> body) {
        AppUser user = resolveUser(principal);
        Long requested = body.containsKey("communityId") && body.get("communityId") != null
                ? Long.valueOf(body.get("communityId").toString()) : null;
        Long communityId = resolveCommunityId(principal, user, requested);
        String towerBlock = String.valueOf(body.get("towerBlock"));
        String emergencyType = body.getOrDefault("emergencyType", "GAS_LEAK").toString();
        String message = String.valueOf(body.get("message"));
        String assemblyPoint = body.getOrDefault("assemblyPoint", "Main Assembly Lawn").toString();
        return ResponseEntity.ok(compactEvacService.triggerTowerEvacuationBroadcast(
                communityId, towerBlock, emergencyType, message, assemblyPoint, user.getId()));
    }

    @GetMapping("/evacuation/{broadcastId}/muster")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<Map<String, Object>> getEvacuationMuster(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long broadcastId) {
        AppUser user = resolveUser(principal);
        Long ownerCommunity = compactEvacService.resolveBroadcastCommunityId(broadcastId);
        if (!TenantAccessGuard.isSuperAdmin(principal) && !ownerCommunity.equals(resolveCommunityId(principal, user, null))) {
            throw new UnauthorizedActionException("Access denied");
        }
        return ResponseEntity.ok(compactEvacService.getMusterSummary(broadcastId));
    }

    @PostMapping("/evacuation/muster/{entryId}/safe")
    @PreAuthorize("hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN','ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')")
    public ResponseEntity<?> markSafe(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long entryId) {
        AppUser user = resolveUser(principal);
        Long ownerCommunity = compactEvacService.resolveMusterCommunityId(entryId);
        if (!TenantAccessGuard.isSuperAdmin(principal) && !ownerCommunity.equals(resolveCommunityId(principal, user, null))) {
            throw new UnauthorizedActionException("Access denied");
        }
        return ResponseEntity.ok(compactEvacService.markSafeAtAssembly(entryId));
    }

    private AppUser resolveUser(UserPrincipal principal) {
        if (principal == null || principal.getId() == null) {
            throw new UnauthorizedActionException("Authentication required");
        }
        return userRepository.findById(principal.getId())
                .orElseThrow(() -> new UnauthorizedActionException("User not found"));
    }

    private Long resolveCommunityId(UserPrincipal principal, AppUser user, Long requested) {
        if (TenantAccessGuard.isSuperAdmin(principal) && requested != null) {
            return requested;
        }
        Long own = user.getCommunity() != null ? user.getCommunity().getId() : principal.getCommunityId();
        if (own == null) {
            throw new UnauthorizedActionException("Community context required");
        }
        if (requested != null && !own.equals(requested)) {
            throw new UnauthorizedActionException("Cross-community request rejected");
        }
        return own;
    }

    private static String text(Map<String, Object> req, String key) {
        Object value = req.get(key);
        return value == null ? null : value.toString();
    }
}
