package com.manacommunity.emergency.legacy.engine;

import com.manacommunity.emergency.legacy.entity.GateLockdownLog.LockdownDirective;
import com.manacommunity.emergency.legacy.entity.SosIncident.EmergencyType;
import org.springframework.stereotype.Component;

@Component("legacyGateLockdownEngine")
public class LegacyGateLockdownEngine {

    public LockdownDirective evaluateDirective(EmergencyType type) {
        if (type == null) return LockdownDirective.NORMAL_RESTORE;
        return switch (type) {
            case FIRE, GAS_LEAK -> LockdownDirective.EVACUATION_OPEN_ALL;
            case SECURITY_INTRUDER, THEFT -> LockdownDirective.LOCKDOWN_CLOSE_ALL;
            case MEDICAL, LIFT_STUCK, GENERAL_PANIC -> LockdownDirective.NORMAL_RESTORE;
        };
    }
}
