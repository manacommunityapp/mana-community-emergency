package com.manacommunity.emergency.legacy.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity(name = "LegacySosIncidentNote")
@Table(name = "sos_incident_note")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SosIncidentNote {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "incident_id", nullable = false)
    private Long incidentId;
    @Column(name = "author_name", length = 150)
    private String authorName;
    @Column(nullable = false, length = 1000)
    private String note;
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;
}
