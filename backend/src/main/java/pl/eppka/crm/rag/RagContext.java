package pl.eppka.crm.rag;

import java.util.List;
import pl.eppka.crm.rag.RagAnswer.Facts;
import pl.eppka.crm.rag.RegulationSentenceRepository.RegulationFragment;

/**
 * Everything known before the answer is written.
 *
 * @param preparedAnswer an answer that needs no language model (facts, hints, "not found"), otherwise null
 * @param warning        shown above the answer when the sources match the question weakly
 * @param carried        what was taken from the previous question: "klient" and/or "parametr"
 * @param place          the paragraph (and point) the question points at, or null
 */
record RagContext(String question, Integer clientId, String clientName, ContractParameter parameter,
                  Facts facts, List<RegulationFragment> sources, String preparedAnswer, String warning,
                  List<String> carried, RegulationPlace place) {

    RagContext(String question, Integer clientId, String clientName, ContractParameter parameter,
               Facts facts, List<RegulationFragment> sources, String preparedAnswer) {
        this(question, clientId, clientName, parameter, facts, sources, preparedAnswer, null, List.of(), null);
    }
}
