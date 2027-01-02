package com.manacommunity.emergency.legacy.controller;

import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.repository.AppUserRepository;
import com.manacommunity.common.user.security.UserPrincipal;
import com.manacommunity.common.exception.UnauthorizedActionException;
import com.manacommunity.emergency.legacy.dto.LegacySosDtos.SosResolveRequest;
import com.manacommunity.emergency.legacy.dto.LegacySosDtos.SosTriggerRequest;
import com.manacommunity.emergency.legacy.service.LegacyEmergencyBroadcastService;
import com.manacommunity.emergency.legacy.service.LegacySosIncidentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController("legacyEmergencySosAliasController")
@RequestMapping("/api/api/v1/emergency")
@RequiredArgsConstructor
public class LegacyEmergencySosAliasController {

    private static final String RESPONDERS = "hasAnyRole('ADMIN','SUPER_ADMIN','COMMUNITY_ADMIN',"
            + "'ESTATE_MANAGER','FACILITY_MANAGER','FACILITY_ADMIN','GUARD','SECURITY','SECURITY_GUARD','SECURITY_STAFF','STAFF')";

    private final LegacySosIncidentService sosService;
    private final AppUserRepository userRepository;
    private final LegacyEmergencyBroadcastService broadcastService;

    @PostMapping("/broadcast")
    @PreAuthorize(RESPONDERS)
    public ResponseEntity<?> broadcast(
            @RequestBody Map<String, Object> req,
            @AuthenticationPrincipal UserPrincipal principal) {
        AppUser user = resolveUser(principal);
        Long communityId = user.getCommunity() != null ? user.getCommunity().getId() : principal.getCommunityId();
        Object channels = req.get("channels");
        return ResponseEntity.ok(broadcastService.broadcast(user, communityId,
                req.get("message") == null ? null : req.get("message").toString(),
                req.get("severity") == null ? null : req.get("severity").toString(),
                channels instanceof List<?> list ? list.stream().map(String::valueOf).toList() : List.of()));
    }

    @PostMapping("/sos/trigger")
    public ResponseEntity<?> triggerSos(
            @RequestBody SosTriggerRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sosService.triggerSos(resolveUser(principal), request));
    }

    @PostMapping("/sos/{id}/resolve")
    @PreAuthorize(RESPONDERS)
    public ResponseEntity<?> resolveSos(
            @PathVariable Long id,
            @RequestBody SosResolveRequest request,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sosService.resolveSos(resolveUser(principal), id, request));
    }

    @PostMapping("/sos/{id}/acknowledge")
    @PreAuthorize(RESPONDERS)
    public ResponseEntity<?> acknowledgeSos(
            @PathVariable Long id,
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(sosService.acknowledgeSos(resolveUser(principal), id));
    }

    @GetMapping("/sos/active")
    @PreAuthorize(RESPONDERS)
    public ResponseEntity<?> activeIncidents(@AuthenticationPrincipal UserPrincipal principal) {
        AppUser user = resolveUser(principal);
        Long communityId = user.getCommunity() != null ? user.getCommunity().getId() : principal.getCommunityId();
        return ResponseEntity.ok(sosService.getActiveIncidents(communityId));
    }

    private AppUser resolveUser(UserPrincipal principal) {
        if (principal == null || principal.getId() == null) {
            throw new UnauthorizedActionException("Authentication required");
        }
        return userRepository.findById(principal.getId())
                .orElseThrow(() -> new UnauthorizedActionException("User not found"));
    }
}
