package com.manacommunity.emergency.legacy.dto;

import com.manacommunity.emergency.legacy.entity.GateLockdownLog.LockdownDirective;
import com.manacommunity.emergency.legacy.entity.SosIncident;
import com.manacommunity.emergency.legacy.entity.SosIncident.EmergencyType;
import com.manacommunity.emergency.legacy.entity.SosIncident.IncidentStatus;
import com.manacommunity.emergency.legacy.entity.SosIncident.Severity;

import java.time.LocalDateTime;

public final class LegacySosDtos {

    private LegacySosDtos() {}

    public record SosTriggerRequest(
            EmergencyType emergencyType,
            Severity severity,
            String flatNumber,
            String buildingBlock,
            Double latitude,
            Double longitude,
            String locationDetails,
            String notes,
            Boolean triggerGateLockdown
    ) {}

    public record SosResolveRequest(
            IncidentStatus status,
            String resolutionNotes,
            Boolean restoreGatesToNormal
    ) {}

    public record GateLockdownRequest(
            LockdownDirective directive,
            String affectedGates,
            String reason,
            Long incidentId
    ) {}

    public record SosBroadcastAlert(
            Long incidentId,
            String emergencyType,
            String severity,
            String residentName,
            String residentPhone,
            String location,
            String status,
            boolean lockdownActive,
            LocalDateTime triggeredAt
    ) {}

    public record SosIncidentResponse(
            Long id,
            Long communityId,
            Long residentId,
            String residentName,
            String residentPhone,
            String flatNumber,
            String buildingBlock,
            String emergencyType,
            String severity,
            String status,
            Double latitude,
            Double longitude,
            String locationDetails,
            String notes,
            boolean lockdownInitiated,
            int slaTargetSeconds,
            LocalDateTime triggeredAt,
            LocalDateTime acknowledgedAt,
            LocalDateTime arrivedAt,
            LocalDateTime resolvedAt,
            String resolutionNotes,
            Integer etaMinutes,
            String responderName
    ) {
        public static SosIncidentResponse from(SosIncident i) {
            return new SosIncidentResponse(
                    i.getId(),
                    i.getCommunity() != null ? i.getCommunity().getId() : null,
                    i.getResident() != null ? i.getResident().getId() : null,
                    i.getResident() != null ? i.getResident().getFullName() : null,
                    i.getResident() != null ? i.getResident().getPhone() : null,
                    i.getFlatNumber(),
                    i.getBuildingBlock(),
                    i.getEmergencyType().name(),
                    i.getSeverity().name(),
                    i.getStatus().name(),
                    i.getLatitude(),
                    i.getLongitude(),
                    i.getLocationDetails(),
                    i.getNotes(),
                    i.isLockdownInitiated(),
                    i.getSlaTargetSeconds(),
                    i.getTriggeredAt(),
                    i.getAcknowledgedAt(),
                    i.getArrivedAt(),
                    i.getResolvedAt(),
                    i.getResolutionNotes(),
                    i.getEtaMinutes(),
                    latestResponder(i)
            );
        }

        private static String latestResponder(SosIncident i) {
            if (i.getDispatches() == null || i.getDispatches().isEmpty()) {
                return null;
            }
            var guard = i.getDispatches().get(i.getDispatches().size() - 1).getGuard();
            return guard == null ? null : guard.getFullName();
        }
    }
}
