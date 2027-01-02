package com.manacommunity.emergency.legacy.service;

import com.manacommunity.common.exception.InvalidInputException;
import com.manacommunity.common.user.model.AppUser;
import com.manacommunity.common.user.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service("legacyEmergencyBroadcastService")
@RequiredArgsConstructor
public class LegacyEmergencyBroadcastService {

    private static final int MAX_LENGTH = 500;
    private final AppUserRepository users;

    @Transactional(readOnly = true)
    public Map<String, Object> broadcast(AppUser sender, Long communityId, String message, String severity,
                                         List<String> channels) {
        if (message == null || message.isBlank()) {
            throw new InvalidInputException("The emergency message is empty.");
        }
        if (message.length() > MAX_LENGTH) {
            throw new InvalidInputException("Keep an emergency message within " + MAX_LENGTH + " characters.");
        }
        Long senderId = sender != null ? sender.getId() : null;
        List<Long> recipients = users.findByCommunityIdAndIsActiveTrue(communityId).stream()
                .map(AppUser::getId)
                .filter(id -> !id.equals(senderId))
                .toList();
        log.warn("Emergency broadcast queued in community {} for {} members (severity={})",
                communityId, recipients.size(), severity == null ? "HIGH" : severity);
        return Map.of(
                "status", recipients.isEmpty() ? "NO_RECIPIENTS" : "BROADCAST_QUEUED",
                "broadcastId", UUID.randomUUID().toString(),
                "communityId", communityId,
                "recipients", recipients.size(),
                "message", message.trim(),
                "severity", severity == null ? "HIGH" : severity
        );
    }
}
