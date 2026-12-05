package pl.eppka.crm.rag;

import java.util.List;
import pl.eppka.crm.rag.RegulationSentenceRepository.RegulationFragment;

/**
 * Result of a question about regulations.
 *
 * @param clientName client the answer is about (chosen or recognised in the question), or null
 * @param facts      values of the contract parameter the question is about, when the client is known
 * @param answer     answer text; null when the language model was needed but failed
 * @param error      why there is no answer (sources are still shown)
 * @param sources    regulation sentences the answer is based on, numbered [1], [2]... in the answer
 */
public record RagAnswer(String clientName, Facts facts, String answer, String error, List<RegulationFragment> sources) {

    /** All values a regulation gives for one parameter; more than one distinct value = the regulation contradicts itself. */
    public record Facts(String label, String unit, List<FactValue> values) {

        public boolean consistent() {
            return values.stream().map(FactValue::value).distinct().count() <= 1;
        }
    }

    public record FactValue(int value, String paragraph, int point, int position, String text) {
    }
}
