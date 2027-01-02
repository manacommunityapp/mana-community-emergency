package com.manacommunity.emergency.legacy.engine;

import com.manacommunity.emergency.legacy.entity.SosIncident;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

@Component("legacySosSlaEngine")
public class LegacySosSlaEngine {

    public int getTargetResponseSeconds(SosIncident.Severity severity) {
        if (severity == null) return 180;
        return switch (severity) {
            case CRITICAL -> 180;
            case HIGH -> 300;
            case MEDIUM -> 600;
            case LOW -> 900;
        };
    }

    public SlaEvaluationResult evaluateResponseSla(LocalDateTime triggeredAt, LocalDateTime arrivedAt, int targetSeconds) {
        if (triggeredAt == null || arrivedAt == null) {
            return new SlaEvaluationResult(0, false);
        }
        long elapsedSeconds = Math.max(0, Duration.between(triggeredAt, arrivedAt).getSeconds());
        return new SlaEvaluationResult(elapsedSeconds, elapsedSeconds > targetSeconds);
    }

    public record SlaEvaluationResult(long elapsedSeconds, boolean isBreached) {}
}
