package ctu.project.DuriCare.knowledge.governance;

import org.springframework.stereotype.Component;

/** Gate A/B integration is not installed. No property, caller or vector response opens this bridge. */
@Component
public class PublicationActivationGate {
    public boolean permitsActivation() {return false;}
}
