package com.manacommunity.emergency.legacy.service;

import com.manacommunity.emergency.model.EmergencyContact;
import com.manacommunity.emergency.repository.EmergencyContactRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service("legacyEmergencyContactDirectory")
@RequiredArgsConstructor
public class LegacyEmergencyContactDirectory {

    private final EmergencyContactRepository repository;

    public record Contact(Long id, String name, String role, String phone, String available) {}

    @Transactional(readOnly = true)
    public List<Contact> forCommunity(Long communityId) {
        return repository.findByCommunityIdAndUserIdIsNullAndIsActiveTrueOrderByPriorityOrderAsc(communityId).stream()
                .filter(c -> c.getPhone() != null && !c.getPhone().isBlank())
                .map(c -> new Contact(
                        c.getId(),
                        c.getName(),
                        c.getContactType() != null ? c.getContactType().name() : c.getRelationship(),
                        c.getPhone(),
                        Boolean.TRUE.equals(c.getIs24x7()) ? "24x7" : ""
                ))
                .toList();
    }
}
