package pl.eppka.crm.rag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FullTextRegulationRetrieverTest {

    @Test
    void extractsDistinctMeaningfulWords() {
        assertThat(FullTextRegulationRetriever.searchTerms("Jakie są warunki REKLAMACJI, reklamacji i zwrotu w 2025?"))
                .containsExactly("warunki", "reklamacji", "zwrotu", "2025");
    }

    @Test
    void ignoresPunctuationAndUnderscores() {
        assertThat(FullTextRegulationRetriever.searchTerms("a_b ... ?!")).isEmpty();
    }

    @Test
    void escapesHtmlLikeTheLegacyPage() {
        assertThat(RagPage.escape("<a href=\"x\">'&'</a>"))
                .isEqualTo("&lt;a href=&quot;x&quot;&gt;&#x27;&amp;&#x27;&lt;/a&gt;");
    }
}
