package pl.eppka.crm.rag;

import java.util.List;
import pl.eppka.crm.record.AccessScope;

/** Finds regulation fragments relevant to a question, limited to clients visible in the caller's scope. */
public interface RegulationRetriever {

    List<RegulationFragment> retrieve(String question, AccessScope scope);
}
