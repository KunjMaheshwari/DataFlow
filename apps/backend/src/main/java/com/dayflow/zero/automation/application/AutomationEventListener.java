package com.dayflow.zero.automation.application;

import com.dayflow.zero.common.events.DomainEntityEvents.AutomationTriggerEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Listens to domain lifecycle events and dispatches them to AutomationEngine.
 * Automation errors never roll back or break the originating domain write.
 */
@Component
public class AutomationEventListener {

    private static final Logger log = LoggerFactory.getLogger(AutomationEventListener.class);

    private final AutomationEngine engine;

    public AutomationEventListener(AutomationEngine engine) {
        this.engine = engine;
    }

    @EventListener
    public void onAutomationTrigger(AutomationTriggerEvent event) {
        try {
            engine.handleEvent(event);
        } catch (Exception ex) {
            log.warn("Automation event handling failed safely for {}: {}",
                    event != null ? event.triggerType() : "null", ex.getMessage());
        }
    }
}
