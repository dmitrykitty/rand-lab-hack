package pl.eppka.crm.rag;

/**
 * What the previous question of the conversation was about, as the assistant page received it in the
 * "kontekst" event. The server keeps no conversation state: the page sends this with a follow-up question.
 */
record PreviousQuestion(Integer clientId, ContractParameter parameter) {}
