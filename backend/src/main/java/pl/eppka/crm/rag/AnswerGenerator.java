package pl.eppka.crm.rag;

import java.util.List;

/** Writes an answer to a question using only the given fragments, citing them as [1], [2]... */
public interface AnswerGenerator {

    /** @throws pl.eppka.crm.api.ApiException with code 503 when the language model is not available */
    String answer(String question, List<RegulationFragment> fragments);
}
