package pl.eppka.crm.rag;

import java.util.List;
import java.util.stream.Collectors;

/** Server-rendered HTML of the /rag page (question form, answer, numbered sources). */
final class RagPage {

    private RagPage() {
    }

    static String render(String question, String answer, List<RegulationFragment> fragments, String error) {
        String sources = fragments.stream()
                .map(f -> "<li><strong>" + escape(f.clientName()) + "</strong> (klient " + f.clientId() + ", znak "
                        + f.position() + ")<blockquote>" + escape(f.text()) + "</blockquote></li>")
                .collect(Collectors.joining());
        String errorHtml = error.isEmpty() ? "" : "<p role=\"alert\">" + escape(error) + "</p>";
        String answerHtml = answer.isEmpty() ? "" : "<h2>Odpowiedź</h2><p>" + escape(answer) + "</p>";
        String sourcesHtml = sources.isEmpty() ? "" : "<h2>Źródła</h2><ol>" + sources + "</ol>";
        return """
                <!doctype html>
                <html lang="pl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>Wyszukiwanie regulaminów</title><link rel="stylesheet" href="/lib/bootstrap.min.css"></head>
                <body><main class="container py-4"><nav><a href="/">Portal klienta</a></nav>
                <h1 class="mt-3">Wyszukiwanie regulaminów</h1>
                <form action="/rag" method="post"><label for="pytanie" class="form-label">Pytanie</label>
                <textarea class="form-control" id="pytanie" name="pytanie" rows="3" required maxlength="500">%s</textarea>
                <button class="btn btn-primary my-3" type="submit">Szukaj</button></form>
                %s%s%s</main></body></html>""".formatted(escape(question), errorHtml, answerHtml, sourcesHtml);
    }

    static String escape(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (char c : text.toCharArray()) {
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                case '\'' -> out.append("&#x27;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
