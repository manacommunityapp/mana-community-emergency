package com.manacommunity.emergency.legacy.service;

import com.manacommunity.common.model.Community;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.repository.AppUserRepository;
import com.manacommunity.emergency.legacy.dto.LegacySosDtos.SosIncidentResponse;
import com.manacommunity.emergency.legacy.engine.LegacyGateLockdownEngine;
import com.manacommunity.emergency.legacy.engine.LegacySosSlaEngine;
import com.manacommunity.emergency.legacy.entity.EvacuationBroadcast;
import com.manacommunity.emergency.legacy.entity.EvacuationMusterRoster;
import com.manacommunity.emergency.legacy.entity.GateLockdownLog;
import com.manacommunity.emergency.legacy.entity.GateLockdownLog.LockdownDirective;
import com.manacommunity.emergency.legacy.entity.SosIncident;
import com.manacommunity.emergency.legacy.entity.SosIncident.EmergencyType;
import com.manacommunity.emergency.legacy.entity.SosIncident.IncidentStatus;
import com.manacommunity.emergency.legacy.entity.SosIncident.Severity;
import com.manacommunity.emergency.legacy.repository.EvacuationBroadcastRepository;
import com.manacommunity.emergency.legacy.repository.EvacuationMusterRosterRepository;
import com.manacommunity.emergency.legacy.repository.GateLockdownLogRepository;
import com.manacommunity.emergency.legacy.repository.SosIncidentRepository;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service("legacyCompactSosAndEvacuationService")
@RequiredArgsConstructor
public class LegacyCompactSosAndEvacuationService {

    private final SosIncidentRepository incidentRepo;
    private final GateLockdownLogRepository lockdownRepo;
    private final EvacuationBroadcastRepository evacuationRepo;
    private final EvacuationMusterRosterRepository rosterRepo;
    private final AppUserRepository userRepo;
    private final LegacySosSlaEngine slaEngine;
    private final LegacyGateLockdownEngine lockdownEngine;

    @Autowired(required = false)
    private SimpMessagingTemplate messagingTemplate;

    private final ConcurrentHashMap<String, ConcurrentHashMap<String, TowerOccupant>> liveTowerPresence = new ConcurrentHashMap<>();

    @Builder
    public record CompactSosFrame(
            Long communityId,
            Long residentId,
            String towerBlock,
            String locationCode,
            EmergencyType emergencyType,
            long clientEpochSec,
            String idempotencyKey,
            int payloadBytes
    ) {}

    @Builder
    public record CompactSosIngestResult(
            boolean deduplicated,
            String ingestChannel,
            boolean sirenOverride,
            Long nearestGuardId,
            int payloadBytes,
            SosIncidentResponse incident
    ) {}

    @Builder
    public record TowerOccupant(
            String category,
            Long personId,
            String name,
            String phone,
            String flatNumber
    ) {}

    @Builder
    public record EvacuationDispatchResult(
            EvacuationBroadcast broadcast,
            long computeTimeMs,
            int totalAlerted,
            List<String> smsFallbackPhones,
            List<EvacuationMusterRoster> roster
    ) {}

    public CompactSosFrame parseCompactFrame(String rawFrame) {
        if (rawFrame == null || rawFrame.isBlank()) {
            throw new IllegalArgumentException("Compact SOS frame is empty");
        }
        String trimmed = rawFrame.trim();
        String[] parts = trimmed.split("\\|", -1);
        if (parts.length < 8 || !"SOS1".equals(parts[0])) {
            throw new IllegalArgumentException("Invalid compact SOS frame format; expected SOS1|comm|res|block|loc|type|ts|idem");
        }
        return CompactSosFrame.builder()
                .communityId(Long.parseLong(parts[1]))
                .residentId(Long.parseLong(parts[2]))
                .towerBlock(parts[3])
                .locationCode(parts[4])
                .emergencyType(decodeType(parts[5]))
                .clientEpochSec(Long.parseLong(parts[6]))
                .idempotencyKey(parts[7])
                .payloadBytes(trimmed.getBytes(StandardCharsets.UTF_8).length)
                .build();
    }

    @Transactional
    public CompactSosIngestResult ingestCompactSos(
            String rawFrame,
            String ingestChannel,
            AppUser resident,
            Community community,
            Long nearestGuardId
    ) {
        CompactSosFrame frame = parseCompactFrame(rawFrame);
        String channel = (ingestChannel != null && !ingestChannel.isBlank()) ? ingestChannel.toUpperCase() : "COMPACT_2G";

        Optional<SosIncident> existing = incidentRepo.findByIdempotencyKey(frame.idempotencyKey());
        if (existing.isPresent()) {
            SosIncident inc = existing.get();
            return CompactSosIngestResult.builder()
                    .deduplicated(true)
                    .ingestChannel(channel)
                    .sirenOverride(inc.isSirenOverride())
                    .nearestGuardId(inc.getNearestGuardId())
                    .payloadBytes(frame.payloadBytes())
                    .incident(SosIncidentResponse.from(inc))
                    .build();
        }

        Severity severity = Severity.CRITICAL;
        int slaSec = slaEngine.getTargetResponseSeconds(severity);
        LockdownDirective directive = lockdownEngine.evaluateDirective(frame.emergencyType());
        boolean lockdown = directive == LockdownDirective.LOCKDOWN_CLOSE_ALL || directive == LockdownDirective.EVACUATION_OPEN_ALL;

        SosIncident incident = incidentRepo.save(SosIncident.builder()
                .community(community)
                .resident(resident)
                .buildingBlock(frame.towerBlock())
                .locationDetails(frame.locationCode())
                .emergencyType(frame.emergencyType())
                .severity(severity)
                .status(IncidentStatus.TRIGGERED)
                .lockdownInitiated(lockdown)
                .slaTargetSeconds(slaSec)
                .idempotencyKey(frame.idempotencyKey())
                .ingestChannel(channel)
                .sirenOverride(true)
                .nearestGuardId(nearestGuardId)
                .triggeredAt(LocalDateTime.now())
                .notes("Compact SOS frame (" + channel + ", " + frame.payloadBytes() + "B) at ts="
                        + Instant.ofEpochSecond(frame.clientEpochSec()))
                .build());

        if (lockdown) {
            lockdownRepo.save(GateLockdownLog.builder()
                    .community(community)
                    .incident(incident)
                    .directive(directive)
                    .reason("Automated directive from compact SOS #" + incident.getId())
                    .initiatedBy(resident)
                    .createdAt(LocalDateTime.now())
                    .build());
        }

        if (messagingTemplate != null && community != null) {
            Map<String, Object> sirenFrame = new LinkedHashMap<>();
            sirenFrame.put("incidentId", incident.getId());
            sirenFrame.put("communityId", community.getId());
            sirenFrame.put("emergencyType", frame.emergencyType().name());
            sirenFrame.put("targetTower", frame.towerBlock());
            sirenFrame.put("locationCode", frame.locationCode());
            sirenFrame.put("nearestGuardId", nearestGuardId != null ? nearestGuardId : 0L);
            sirenFrame.put("alarmAudioChannel", "STREAM_ALARM");
            sirenFrame.put("fullScreenIntent", true);
            sirenFrame.put("ingestChannel", channel);
            try {
                messagingTemplate.convertAndSend("/topic/community/" + community.getId() + "/sos/critical", (Object) sirenFrame);
            } catch (Exception ignored) {}
        }

        return CompactSosIngestResult.builder()
                .deduplicated(false)
                .ingestChannel(channel)
                .sirenOverride(true)
                .nearestGuardId(nearestGuardId)
                .payloadBytes(frame.payloadBytes())
                .incident(SosIncidentResponse.from(incident))
                .build();
    }

    @Transactional
    public EvacuationDispatchResult triggerTowerEvacuationBroadcast(
            Long communityId,
            String towerBlock,
            String emergencyType,
            String message,
            String assemblyPoint,
            Long triggeredByUserId
    ) {
        long startNs = System.nanoTime();
        String normTower = towerBlock.trim().toUpperCase();
        Map<String, TowerOccupant> deduplicatedRoster = new LinkedHashMap<>();

        Map<String, TowerOccupant> cached = liveTowerPresence.get(communityId + ":" + normTower);
        if (cached != null) {
            deduplicatedRoster.putAll(cached);
        }

        for (AppUser u : userRepo.findByCommunityIdAndIsActiveTrue(communityId)) {
            if (u.getFlatNo() != null && normTower.equalsIgnoreCase(u.getFlatNo().split("-")[0].trim())) {
                deduplicatedRoster.putIfAbsent("RESIDENT:" + u.getId(), new TowerOccupant(
                        "RESIDENT", u.getId(), u.getFullName(), u.getPhone(), u.getFlatNo()));
            }
        }

        int residents = 0, staff = 0, visitors = 0;
        List<String> smsFallbackPhones = new ArrayList<>();
        for (TowerOccupant occ : deduplicatedRoster.values()) {
            switch (occ.category()) {
                case "RESIDENT" -> residents++;
                case "DOMESTIC_STAFF" -> {
                    staff++;
                    if (occ.phone() != null && !occ.phone().isBlank()) smsFallbackPhones.add(occ.phone());
                }
                case "VISITOR" -> {
                    visitors++;
                    if (occ.phone() != null && !occ.phone().isBlank()) smsFallbackPhones.add(occ.phone());
                }
            }
        }

        EvacuationBroadcast broadcast = evacuationRepo.save(EvacuationBroadcast.builder()
                .communityId(communityId)
                .towerBlock(normTower)
                .emergencyType(emergencyType != null ? emergencyType : "GAS_LEAK")
                .severity("CRITICAL")
                .message(message)
                .assemblyPoint(assemblyPoint != null ? assemblyPoint : "Main Assembly Lawn")
                .residentsCount(residents)
                .staffCount(staff)
                .visitorsCount(visitors)
                .smsFallbackCount(smsFallbackPhones.size())
                .triggeredBy(triggeredByUserId)
                .build());

        List<EvacuationMusterRoster> savedRoster = new ArrayList<>();
        for (TowerOccupant occ : deduplicatedRoster.values()) {
            savedRoster.add(rosterRepo.save(EvacuationMusterRoster.builder()
                    .broadcastId(broadcast.getId())
                    .communityId(communityId)
                    .towerBlock(normTower)
                    .personCategory(occ.category())
                    .personId(occ.personId())
                    .personName(occ.name() != null ? occ.name() : "Occupant")
                    .contactPhone(occ.phone())
                    .flatNumber(occ.flatNumber())
                    .status("ALERTED")
                    .build()));
        }

        if (messagingTemplate != null) {
            try {
                Map<String, Object> evacPayload = Map.of(
                        "broadcastId", broadcast.getId(),
                        "towerBlock", normTower,
                        "emergencyType", broadcast.getEmergencyType(),
                        "message", message,
                        "assemblyPoint", broadcast.getAssemblyPoint(),
                        "totalAlerted", savedRoster.size()
                );
                messagingTemplate.convertAndSend("/topic/community/" + communityId + "/evacuation/" + normTower, (Object) evacPayload);
            } catch (Exception ignored) {}
        }

        long elapsedMs = Math.max(1L, (System.nanoTime() - startNs) / 1_000_000L);
        return EvacuationDispatchResult.builder()
                .broadcast(broadcast)
                .computeTimeMs(elapsedMs)
                .totalAlerted(savedRoster.size())
                .smsFallbackPhones(smsFallbackPhones)
                .roster(savedRoster)
                .build();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getMusterSummary(Long broadcastId) {
        List<EvacuationMusterRoster> entries = rosterRepo.findByBroadcastIdOrderByPersonCategoryAscFlatNumberAsc(broadcastId);
        long safe = entries.stream().filter(e -> "SAFE_AT_ASSEMBLY".equals(e.getStatus())).count();
        return Map.of(
                "broadcastId", broadcastId,
                "totalAlerted", entries.size(),
                "safeCount", safe,
                "unaccountedCount", entries.size() - safe,
                "entries", entries
        );
    }

    @Transactional(readOnly = true)
    public Long resolveBroadcastCommunityId(Long broadcastId) {
        return evacuationRepo.findById(broadcastId)
                .map(EvacuationBroadcast::getCommunityId)
                .orElseThrow(() -> new IllegalArgumentException("Evacuation broadcast not found: " + broadcastId));
    }

    @Transactional(readOnly = true)
    public Long resolveMusterCommunityId(Long musterEntryId) {
        return rosterRepo.findById(musterEntryId)
                .map(EvacuationMusterRoster::getCommunityId)
                .orElseThrow(() -> new IllegalArgumentException("Muster entry not found: " + musterEntryId));
    }

    @Transactional
    public EvacuationMusterRoster markSafeAtAssembly(Long musterEntryId) {
        EvacuationMusterRoster entry = rosterRepo.findById(musterEntryId)
                .orElseThrow(() -> new IllegalArgumentException("Muster entry not found: " + musterEntryId));
        entry.setStatus("SAFE_AT_ASSEMBLY");
        entry.setMarkedSafeAt(LocalDateTime.now());
        return rosterRepo.save(entry);
    }

    private EmergencyType decodeType(String code) {
        String c = code != null ? code.trim().toUpperCase() : "L";
        return switch (c) {
            case "L", "LIFT_STUCK" -> EmergencyType.LIFT_STUCK;
            case "F", "FIRE" -> EmergencyType.FIRE;
            case "G", "GAS_LEAK" -> EmergencyType.GAS_LEAK;
            case "M", "MEDICAL" -> EmergencyType.MEDICAL;
            case "S", "SECURITY_INTRUDER" -> EmergencyType.SECURITY_INTRUDER;
            case "T", "THEFT" -> EmergencyType.THEFT;
            default -> EmergencyType.GENERAL_PANIC;
        };
    }
}
