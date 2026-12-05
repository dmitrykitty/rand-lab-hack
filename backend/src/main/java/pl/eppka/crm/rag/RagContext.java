package pl.eppka.crm.rag;

import java.util.List;
import pl.eppka.crm.rag.RagAnswer.Facts;
import pl.eppka.crm.rag.RegulationSentenceRepository.RegulationFragment;

record RagContext(String question, Integer clientId, String clientName, ContractParameter parameter,
                  Facts facts, List<RegulationFragment> sources, String preparedAnswer, String warning) {

    RagContext(String question, Integer clientId, String clientName, ContractParameter parameter,
               Facts facts, List<RegulationFragment> sources, String preparedAnswer) {
        this(question, clientId, clientName, parameter, facts, sources, preparedAnswer, null);
    }
}
