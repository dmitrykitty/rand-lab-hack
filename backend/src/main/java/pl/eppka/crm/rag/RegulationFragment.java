package pl.eppka.crm.rag;

/**
 * A piece of a client's regulation ({@code klienci.regulamin}) used as a source for an answer.
 *
 * @param position 1-based character offset of the fragment inside the regulation
 */
public record RegulationFragment(int clientId, String clientName, int position, String text) {
}
