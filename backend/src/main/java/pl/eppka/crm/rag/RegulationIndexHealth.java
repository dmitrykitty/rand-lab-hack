package pl.eppka.crm.rag;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Part of /actuator/health: the backend reports "not ready" until the startup indexing of regulations finished,
 * so {@code docker compose up --wait} does not hand out a search with a half-built index.
 */
@Component("regulationIndex")
@RequiredArgsConstructor
class RegulationIndexHealth implements HealthIndicator {

    private final RegulationIndexer indexer;

    @Override
    public Health health() {
        return indexer.isInitialIndexDone()
                ? Health.up().build()
                : Health.outOfService().withDetail("reason", "indexing regulations").build();
    }
}
