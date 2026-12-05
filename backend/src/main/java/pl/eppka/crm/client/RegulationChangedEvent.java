package pl.eppka.crm.client;

/** Published when a client is created or edited, so its regulation is indexed again after the commit. */
public record RegulationChangedEvent(Integer clientId) {
}
