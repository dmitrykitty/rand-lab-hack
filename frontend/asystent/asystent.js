"use strict";

const byId = id => document.getElementById(id);
const clientSelect = byId("client");
const questionInput = byId("question");
const send = byId("send");
const chatTab = byId("chat-tab");
const factsTab = byId("facts-tab");
const factsStatus = byId("facts-status");
const contractFacts = byId("contract-facts");
const chatScroll = byId("chat-scroll");
const chatHistory = byId("history");
const questionList = byId("question-list");
const examples = byId("examples");
const chatStatus = byId("chat-status");
const sourceList = byId("source-list");
const sourcePlaceholder = byId("source-placeholder");
const sourceSection = byId("source-section");
const sourceCount = byId("source-count");
const regulationText = byId("regulation-text");
const regulationClient = byId("regulation-client");
const regulationStatus = byId("regulation-status");
const selectionForm = byId("selection-form");
const selectionQuestion = byId("selection-question");
const selectionSend = byId("selection-send");
const selectionStatus = byId("selection-status");
const markNav = byId("mark-nav");
const markLabel = byId("mark-label");
const markCount = byId("mark-count");
const maxSelectionLength = 4000;
const session = new AbortController();
const parameterLabels = {
    CHANGE_NOTICE_DAYS: "wejście w życie zmian regulaminu",
    COMPLAINT_REVIEW_DAYS: "czas rozpatrzenia reklamacji",
    COMPLAINT_DEADLINE_DAYS: "termin zgłoszenia reklamacji",
    NOTICE_PERIOD_MONTHS: "okres wypowiedzenia umowy",
    RESPONSE_TIME_HOURS: "czas reakcji na zgłoszenie",
    PAYMENT_TERM_DAYS: "termin płatności faktury",
    DISCOUNT_PERCENT: "rabat za opłacenie z góry",
    LIABILITY_CAP_MONTHS: "limit odpowiedzialności wykonawcy"
};
const conversations = new Map();
let activeConversation = conversationFor(clientSelect.value);
let factsRequest;
let regulationRequest;
let displayedRegulation;
let selectedExcerpt;
let selectingWithMouse = false;
let activeSourceTurn;
let nextTurn = 1;
let marks = [];
let currentMark = -1;

function element(tag, text = "", className) {
    const node = document.createElement(tag);
    node.textContent = text;
    if (className) {
        node.className = className;
    }
    return node;
}

async function api(path, options = {}) {
    const response = await fetch("/asystent/api/" + path, { credentials: "same-origin", ...options });
    if (response.status === 401) {
        session.abort();
        factsRequest?.abort();
        byId("workspace").hidden = true;
        chatHistory.replaceChildren();
        questionList.replaceChildren();
        sourceList.replaceChildren();
        contractFacts.replaceChildren();
        clearRegulation();
        clientSelect.length = 1;
        conversations.clear();
        activeConversation = null;
        activeSourceTurn = undefined;
        byId("gate").hidden = false;
        byId("gate-status").textContent = "Asystent korzysta z sesji portalu klienta.";
        byId("login-link").hidden = false;
        throw new DOMException("Sesja wygasła.", "AbortError");
    }
    if (!response.ok) {
        const error = await response.json().catch(() => null);
        throw new Error(error?.blad || "Nie udało się wykonać żądania.");
    }
    return response;
}

async function loadClients() {
    byId("retry").hidden = true;
    byId("gate-status").textContent = "Sprawdzanie sesji…";
    try {
        const response = await api("klienci", { signal: session.signal });
        for (const client of await response.json()) {
            const option = element("option", client.nazwa);
            option.value = client.id;
            clientSelect.append(option);
        }
        byId("gate").hidden = true;
        byId("workspace").hidden = false;
    } catch (error) {
        if (error.name !== "AbortError") {
            byId("gate-status").textContent = "Nie udało się pobrać listy klientów.";
            byId("retry").hidden = false;
        }
    }
}

/** Places of all values of one contract parameter, to mark them together in the regulation. */
function referencesOf(fact) {
    return fact.wartosci.map(value => ({ position: value.position, text: value.text }));
}

/** "§ 1. Definicje" + 2 -> "§ 1 pkt 2" (the full name is in the tooltip). */
function shortPlace(paragraph, point) {
    const number = /^§\s*\d+/.exec(paragraph ?? "")?.[0] ?? paragraph;
    return point == null ? number : number + " pkt " + point;
}

/**
 * How well a source matches the question. Thresholds follow the calibration in RagService: best similarity of
 * answerable questions is ~0.47-0.75, off-topic ones stay below ~0.49; the exact value is in the tooltip.
 */
function relevance(source) {
    const how = { wektor: "znaczenie", slowa: "słowa kluczowe", oba: "znaczenie i słowa kluczowe" }[source.dopasowanie];
    if (source.dopasowanie === "fakt") {
        return { label: "dokładne", className: "exact", title: "Zapis, w którym regulamin podaje ten parametr" };
    }
    if (source.dopasowanie === "zaznaczenie") {
        return null;
    }
    if (source.dopasowanie === "miejsce") {
        return { label: "wskazane miejsce", className: "exact", title: "Zdanie z paragrafu wskazanego w pytaniu" };
    }
    if (source.trafnosc == null) {
        return { label: "słowa kluczowe", className: "medium", title: "Znalezione po słowach kluczowych" };
    }
    const value = source.trafnosc.toFixed(2).replace(".", ",");
    const level = source.trafnosc >= 0.6 ? ["wysoka", "high"] : source.trafnosc >= 0.5 ? ["średnia", "medium"] : ["niska", "low"];
    return { label: level[0], className: level[1], title: "Podobieństwo do pytania: " + value + (how ? " · dopasowanie: " + how : "") };
}

function relevanceBadge(source) {
    const info = relevance(source);
    if (!info) {
        return document.createTextNode("");
    }
    const badge = element("span", info.label, "relevance " + info.className);
    badge.title = info.title;
    return badge;
}

function distinctValues(fact) {
    return new Set(fact.wartosci.map(value => value.value)).size;
}

function placeButton(fact, clientId, value, index) {
    const button = element("button", shortPlace(value.paragraph, value.point), "document-link fact-place");
    button.type = "button";
    button.title = value.paragraph + ", pkt " + value.point;
    button.addEventListener("click", () => openRegulation(clientId, referencesOf(fact), index, fact.etykieta));
    return button;
}

/** Values grouped by value: "24 dni · § 1 pkt 2"; a consistent value lists its places only on demand. */
function factValues(fact, clientId) {
    const groups = new Map();
    fact.wartosci.forEach((value, index) => {
        if (!groups.has(value.value)) {
            groups.set(value.value, []);
        }
        groups.get(value.value).push({ value, index });
    });
    const list = element("ul", "", "fact-values");
    for (const [number, places] of groups) {
        const item = element("li");
        item.append(element("strong", number + " " + fact.jednostka));
        const where = element("span", "", "fact-reference");
        places.forEach(({ value, index }, i) => {
            where.append(i ? ", " : "", placeButton(fact, clientId, value, index));
        });
        if (!fact.sprzeczne && places.length > 1) {
            const details = element("details", "", "fact-places");
            details.append(element("summary", "w " + places.length + " miejscach"), where);
            item.append(" ", details);
        } else {
            item.append(" · ", where);
        }
        list.append(item);
    }
    return list;
}

function factTable(facts, clientId) {
    const wrapper = element("div", "", "facts-scroll");
    const table = element("table", "", "table facts-table");
    const header = table.createTHead().insertRow();
    for (const label of ["Parametr", "Wartości w regulaminie", "Status"]) {
        const cell = element("th", label);
        cell.scope = "col";
        header.append(cell);
    }
    const body = table.createTBody();
    for (const fact of facts) {
        const row = body.insertRow();
        const label = element("th", fact.etykieta);
        label.scope = "row";
        row.append(label);
        const values = row.insertCell();
        const status = row.insertCell();
        if (!fact.wartosci.length) {
            values.textContent = "—";
            status.append(element("span", "brak danych", "fact-status unavailable"));
            continue;
        }
        values.append(factValues(fact, clientId));
        status.append(fact.sprzeczne
            ? element("span", "niespójny (" + distinctValues(fact) + " wartości)", "fact-status warning")
            : element("span", "spójny", "fact-status"));
    }
    wrapper.append(table);
    return wrapper;
}

/** Contradictory parameters first (most values first), then consistent ones, then those without data. */
function byConsistency(a, b) {
    const rank = fact => fact.sprzeczne ? 0 : fact.wartosci.length ? 1 : 2;
    return rank(a) - rank(b) || (rank(a) === 0 ? distinctValues(b) - distinctValues(a) : 0);
}

async function loadFacts() {
    factsRequest?.abort();
    contractFacts.replaceChildren();
    if (!clientSelect.value) {
        factsStatus.textContent = "Wybierz klienta, aby zobaczyć parametry umowy.";
        return;
    }
    const controller = new AbortController();
    const clientId = clientSelect.value;
    factsRequest = controller;
    factsStatus.textContent = "Pobieranie parametrów…";
    try {
        const query = new URLSearchParams({ klientId: clientId });
        const response = await api("fakty?" + query, { signal: controller.signal });
        const facts = await response.json();
        controller.signal.throwIfAborted();
        const inconsistent = facts.filter(fact => fact.sprzeczne).length;
        const summary = element("p", "", "facts-summary");
        summary.append(element("strong", inconsistent + " z " + facts.length),
            " parametrów umowy ma w tym regulaminie sprzeczne wartości. Kliknij miejsce, aby zobaczyć je w treści.");
        contractFacts.append(summary, factTable([...facts].sort(byConsistency), clientId));
        factsStatus.textContent = "";
    } catch (error) {
        if (!controller.signal.aborted) {
            factsStatus.textContent = error.message;
        }
    }
}

function selectTab(tab) {
    const chat = tab === chatTab;
    for (const button of [chatTab, factsTab]) {
        button.setAttribute("aria-selected", String(button === tab));
        button.tabIndex = button === tab ? 0 : -1;
        byId(button.getAttribute("aria-controls")).hidden = button !== tab;
    }
    if (chat) {
        factsRequest?.abort();
    } else {
        loadFacts();
    }
}

function sourceId(turn, number) {
    return "zrodlo-" + turn.id + "-" + number;
}

function closeSelectionPrompt() {
    selectedExcerpt = undefined;
    selectionForm.hidden = true;
    selectionQuestion.value = "";
    globalThis.CSS?.highlights?.delete("regulation-selection");
}

function updateSelectionStatus() {
    if (!selectedExcerpt) {
        return;
    }
    const tooLong = selectedExcerpt.text.length > maxSelectionLength;
    const busy = Boolean(activeConversation?.status);
    selectionSend.disabled = tooLong || busy;
    selectionStatus.textContent = tooLong ? "Zaznacz maksymalnie 4000 znaków."
        : busy ? "Poczekaj na bieżącą odpowiedź." : "";
}

function showSelectionPrompt() {
    const selection = window.getSelection();
    if (!displayedRegulation || !selection || selection.isCollapsed || selection.rangeCount !== 1) {
        closeSelectionPrompt();
        return;
    }
    const range = selection.getRangeAt(0);
    const text = range.toString();
    if (!regulationText.contains(range.commonAncestorContainer) || !text.trim()) {
        closeSelectionPrompt();
        return;
    }

    const prefix = document.createRange();
    prefix.selectNodeContents(regulationText);
    prefix.setEnd(range.startContainer, range.startOffset);
    const position = prefix.toString().length + 1;
    if (!displayedRegulation.tekst.startsWith(text, position - 1)) {
        closeSelectionPrompt();
        return;
    }
    selectedExcerpt = { clientId: displayedRegulation.klientId, position, text };
    if (globalThis.CSS?.highlights && typeof globalThis.Highlight === "function") {
        CSS.highlights.set("regulation-selection", new Highlight(range.cloneRange()));
    }
    updateSelectionStatus();
    selectionForm.hidden = false;
    const anchor = range.getBoundingClientRect();
    const viewport = document.documentElement;
    const left = Math.max(8, Math.min(anchor.left, viewport.clientWidth - selectionForm.offsetWidth - 8));
    const top = anchor.bottom + selectionForm.offsetHeight + 8 <= viewport.clientHeight
        ? anchor.bottom + 8 : Math.max(8, anchor.top - selectionForm.offsetHeight - 8);
    selectionForm.style.left = left + "px";
    selectionForm.style.top = top + "px";
}

function dismissSelectionPrompt() {
    const selection = window.getSelection();
    if (selection?.anchorNode && regulationText.contains(selection.anchorNode)) {
        selection.removeAllRanges();
    }
    closeSelectionPrompt();
}

function clearRegulation(message = "Wybierz klienta lub otwórz cytat z odpowiedzi.") {
    closeSelectionPrompt();
    regulationRequest?.abort();
    regulationRequest = null;
    displayedRegulation = null;
    regulationClient.hidden = true;
    regulationClient.textContent = "";
    regulationText.hidden = true;
    regulationText.replaceChildren();
    regulationStatus.textContent = message;
    marks = [];
    currentMark = -1;
    updateMarkNav();
}

function updateMarkNav() {
    markNav.hidden = marks.length < 2 || currentMark < 0;
    markCount.textContent = markNav.hidden ? "" : (currentMark + 1) + " / " + marks.length;
}

function showMark(index) {
    marks[currentMark]?.classList.remove("current");
    currentMark = (index + marks.length) % marks.length;
    const mark = marks[currentMark];
    mark.classList.add("current");
    mark.focus({ preventScroll: true });
    mark.scrollIntoView({ block: "center" });
    updateMarkNav();
}

/**
 * Shows the regulation with the given places marked (e.g. every place of one contract parameter, or all sources
 * of an answer); {@code current} is the reference to scroll to. A selection (focusReference = false) is only tinted.
 */
function renderRegulation(regulation, references = [], current = 0, focusReference = true, label = "") {
    const scrollPosition = regulationText.scrollTop;
    closeSelectionPrompt();
    regulationClient.hidden = false;
    regulationClient.textContent = regulation.klient;
    regulationText.hidden = false;
    regulationStatus.textContent = "";
    markLabel.textContent = label;
    marks = [];
    currentMark = -1;

    const found = [];
    let missing = 0;
    references.forEach((reference, index) => {
        // The index uses 1-based offsets in the original Java string (UTF-16, like JS).
        const offset = reference.position - 1;
        if (Number.isInteger(offset) && offset >= 0 && reference.text
            && regulation.tekst.startsWith(reference.text, offset)) {
            found.push({ offset, end: offset + reference.text.length, index });
        } else {
            missing++;
        }
    });
    found.sort((a, b) => a.offset - b.offset);
    const nodes = [];
    let from = 0;
    for (const item of found) {
        if (item.offset < from) {
            continue;  // overlapping place: the first one already covers it
        }
        nodes.push(element("span", regulation.tekst.slice(from, item.offset)));
        const mark = element("mark", regulation.tekst.slice(item.offset, item.end),
            focusReference ? "document-highlight" : "document-selection");
        mark.tabIndex = -1;
        mark.dataset.reference = String(item.index);
        nodes.push(mark);
        if (focusReference) {
            marks.push(mark);
        }
        from = item.end;
    }
    nodes.push(element("span", regulation.tekst.slice(from)));
    regulationText.replaceChildren(...nodes);
    if (missing) {
        regulationStatus.textContent = found.length
            ? "Części zaznaczeń nie można wskazać w aktualnej treści regulaminu."
            : "Nie można wskazać cytatu w aktualnej treści regulaminu.";
    }
    if (!focusReference) {
        regulationText.scrollTop = scrollPosition;
        updateMarkNav();
        return;
    }
    if (!marks.length) {
        regulationText.scrollTop = 0;
        updateMarkNav();
        return;
    }
    const wanted = marks.findIndex(mark => Number(mark.dataset.reference) === current);
    showMark(wanted >= 0 ? wanted : 0);
}

async function openRegulation(clientId, references = [], current = 0, label = "") {
    if (!clientId) {
        clearRegulation();
        return;
    }
    if (displayedRegulation?.klientId !== Number(clientId)) {
        clearRegulation("Pobieranie regulaminu…");
        const controller = new AbortController();
        regulationRequest = controller;
        try {
            const query = new URLSearchParams({ klientId: clientId });
            const response = await api("regulamin?" + query, { signal: controller.signal });
            const regulation = await response.json();
            controller.signal.throwIfAborted();
            displayedRegulation = regulation;
        } catch (error) {
            if (!controller.signal.aborted) {
                regulationStatus.textContent = error.message;
            }
            return;
        }
    }
    renderRegulation(displayedRegulation, references, current, true, label);
}

/** The regulation as it belongs to a past answer: with its parameter places marked, if it had any. */
function showTurnRegulation(turn) {
    if (turn.marks) {
        openRegulation(turn.marks.clientId, turn.marks.references, 0, turn.marks.label);
    } else {
        openRegulation(turn.clientId || clientSelect.value);
    }
}

function openSource(turn, source) {
    if (activeSourceTurn !== turn) {
        showSources(turn);
    }
    sourceList.querySelector(".selected")?.classList.remove("selected");
    byId(sourceId(turn, source.numer)).classList.add("selected");
    // mark all shown sources of this answer that come from the same regulation, starting at the clicked one
    const shown = visibleSources(turn).includes(source) ? visibleSources(turn) : turn.sources;
    const sameRegulation = shown.filter(item => item.klientId === source.klientId);
    openRegulation(source.klientId, sameRegulation.map(item => ({ position: item.pozycja, text: item.tekst })),
        sameRegulation.indexOf(source), "Źródła odpowiedzi");
}

function renderQuestionList() {
    const turns = activeConversation.turns;
    byId("questions-placeholder").hidden = turns.length > 0;
    questionList.replaceChildren();
    for (const turn of turns) {
        const item = element("li");
        const button = element("button", turn.question);
        button.type = "button";
        if (turn === activeSourceTurn) {
            button.setAttribute("aria-current", "true");
        }
        button.addEventListener("click", () => {
            if (chatTab.getAttribute("aria-selected") !== "true") {
                selectTab(chatTab);
            }
            showSources(turn);
            showTurnRegulation(turn);
            turn.article.focus({ preventScroll: true });
            turn.article.scrollIntoView({ block: "nearest" });
        });
        item.append(button);
        questionList.append(item);
    }
}

function showSources(turn) {
    const changed = activeSourceTurn !== turn;
    activeSourceTurn = turn;
    if (changed) {
        renderQuestionList();
    }
    sourceList.replaceChildren();
    const sources = turn ? visibleSources(turn) : [];
    const count = sources.length;
    sourceCount.textContent = String(count);
    sourceCount.hidden = count === 0;
    sourcePlaceholder.hidden = count > 0;
    if (changed) {
        sourceSection.open = false;
    }
    if (!turn) {
        sourcePlaceholder.textContent = "Źródła pojawią się po zadaniu pytania.";
        return;
    }
    sourcePlaceholder.textContent = turn.waiting
        ? "Wyszukiwanie fragmentów regulaminu…"
        : "Brak źródeł dla tej odpowiedzi.";
    for (const source of sources) {
        const card = element("li", "", "source-card");
        card.id = sourceId(turn, source.numer);
        const heading = element("button", "", "document-link");
        heading.type = "button";
        heading.append(element("span", "[" + source.numer + "]", "source-number"),
            element("span", source.klient));
        heading.addEventListener("click", () => openSource(turn, source));
        const location = source.punkt == null ? source.paragraf : source.paragraf + " · pkt " + source.punkt;
        const locationLine = element("div", location + " ", "source-location");
        locationLine.append(relevanceBadge(source));
        card.append(heading,
            locationLine,
            element("p", source.tekst));
        sourceList.append(card);
    }
}

/** "[2]", "[1, 3]", "[1-3, 4]" -> source numbers; the model does not always cite one source per bracket. */
function citedNumbers(inside) {
    const numbers = [];
    for (const part of inside.split(",")) {
        const range = part.trim().match(/^(\d{1,3})\s*[-–]\s*(\d{1,3})$/);
        if (range) {
            for (let n = Number(range[1]); n <= Number(range[2]) && numbers.length < 20; n++) {
                numbers.push(n);
            }
        } else if (/^\d{1,3}$/.test(part.trim())) {
            numbers.push(Number(part.trim()));
        }
    }
    return numbers;
}

function appendText(turn, text) {
    const last = turn.answer.lastElementChild;
    if (last?.tagName === "SPAN") {
        last.textContent += text;
    } else {
        turn.answer.append(element("span", text));
    }
}

function appendAnswer(turn, chunk, flush = false) {
    let text = turn.pending + chunk;
    turn.pending = "";
    if (!flush) {
        const partial = text.match(/\[[\d\s,–-]{0,24}$/);
        if (partial) {
            turn.pending = partial[0];
            text = text.slice(0, partial.index);
        }
    }
    let from = 0;
    for (const match of text.matchAll(/\[(\d{1,3}(?:\s*[-–,]\s*\d{1,3})*)\]/g)) {
        const sources = citedNumbers(match[1])
            .map(number => turn.sources.find(item => item.numer === number))
            .filter(Boolean);
        sources.forEach(source => turn.cited.add(source.numer));
        if (!sources.length) {
            continue;
        }
        appendText(turn, text.slice(from, match.index));
        sources.forEach(source => {
            const link = element("a", "[" + source.numer + "]", "citation");
            link.href = "#" + sourceId(turn, source.numer);
            link.setAttribute("aria-label", "Pokaż źródło " + source.numer);
            link.addEventListener("click", event => {
                event.preventDefault();
                openSource(turn, source);
            });
            turn.answer.append(link);
        });
        from = match.index + match[0].length;
    }
    if (from < text.length) {
        appendText(turn, text.slice(from));
    }
}

function conversationFor(clientId) {
    if (!conversations.has(clientId)) {
        conversations.set(clientId, { turns: [], draft: "", status: "" });
    }
    return conversations.get(clientId);
}

function setChatStatus(conversation, status) {
    conversation.status = status;
    if (conversation === activeConversation) {
        chatStatus.textContent = status;
        send.disabled = Boolean(status);
        updateSelectionStatus();
    }
}

function followingChat(turn) {
    return turn.conversation === activeConversation && !byId("chat-panel").hidden
        && chatScroll.scrollHeight - chatScroll.scrollTop - chatScroll.clientHeight < 72;
}

function scrollToLatestQuestion() {
    chatScroll.scrollTop = chatScroll.scrollHeight;
}

function switchConversation() {
    activeConversation.draft = questionInput.value;
    activeConversation = conversationFor(clientSelect.value);
    const { turns, draft, status } = activeConversation;
    chatHistory.replaceChildren(...turns.map(turn => turn.article));
    examples.hidden = turns.length > 0;
    questionInput.value = draft;
    setChatStatus(activeConversation, status);
    showSources(turns.at(-1));
    if (turns.length) {
        showTurnRegulation(turns.at(-1));
    } else {
        openRegulation(clientSelect.value);
    }
    scrollToLatestQuestion();
}

function startTurn(question, conversation, excerpt) {
    const article = element("article", "", "turn");
    article.tabIndex = -1;
    const turn = {
        id: nextTurn++, article, question, conversation, clientId: null, parameter: null, contextKnown: false,
        sources: [], cited: new Set(), answered: false, showAll: false, pending: "", waiting: true,
        excerpt,
        context: element("p", "", "turn-context"),
        facts: element("div"),
        answer: element("div", "", "turn-answer"),
        sourceRow: element("div", "", "turn-sources")
    };
    turn.context.hidden = true;
    turn.sourceRow.hidden = true;
    article.append(element("h2", question, "turn-question"));
    if (excerpt) {
        article.append(element("blockquote", excerpt.text, "turn-excerpt"));
    }
    article.append(turn.context, turn.facts, turn.answer, turn.sourceRow);
    conversation.turns.push(turn);
    chatHistory.append(article);
    examples.hidden = true;
    showSources(turn);
    if (!excerpt) {
        openRegulation(clientSelect.value);
    }
    scrollToLatestQuestion();
    return turn;
}

/**
 * Sources the answer is based on. Once the model has answered and cited some of them, only those are shown:
 * the rest were found by the search but not used, and would only distract. They stay one click away.
 */
function visibleSources(turn) {
    return !turn.answered || turn.showAll || !turn.cited.size
        ? turn.sources : turn.sources.filter(source => turn.cited.has(source.numer));
}

/** After the answer: keep the cited sources, unless the model cited none (then all of them stay). */
function finishSources(turn) {
    turn.answered = true;
    if (turn.marks || !turn.cited.size || turn.cited.size >= turn.sources.length) {
        return;
    }
    renderTurnSources(turn);
    if (activeSourceTurn === turn) {
        showSources(turn);
    }
}

/** Numbered sources right under the answer; a click marks them in the regulation. */
function renderTurnSources(turn) {
    turn.sourceRow.replaceChildren();
    turn.sourceRow.hidden = !turn.sources.length;
    if (!turn.sources.length) {
        return;
    }
    const sources = visibleSources(turn);
    const manyRegulations = new Set(sources.map(source => source.klientId)).size > 1;
    turn.sourceRow.append(element("span", "Źródła:", "turn-sources-label"));
    for (const source of sources) {
        const chip = element("button", "", "source-chip");
        chip.type = "button";
        chip.title = source.klient + " · " + source.paragraf + (source.punkt == null ? "" : ", pkt " + source.punkt);
        chip.append(element("span", "[" + source.numer + "]", "source-number"),
            element("span", (manyRegulations ? source.klient + ", " : "") + shortPlace(source.paragraf, source.punkt)),
            relevanceBadge(source));
        chip.addEventListener("click", () => openSource(turn, source));
        turn.sourceRow.append(chip);
    }
    const unused = turn.sources.length - turn.sources.filter(source => turn.cited.has(source.numer)).length;
    if (turn.answered && turn.cited.size && unused > 0) {
        const toggle = element("button", turn.showAll ? "Ukryj nieużyte" : "+ " + unused + " nieużyte w odpowiedzi",
            "sources-toggle");
        toggle.type = "button";
        toggle.title = "Fragmenty znalezione przez wyszukiwanie, na które odpowiedź się nie powołuje";
        toggle.addEventListener("click", () => {
            turn.showAll = !turn.showAll;
            renderTurnSources(turn);
            if (activeSourceTurn === turn) {
                showSources(turn);
            }
            turn.sourceRow.querySelector(".sources-toggle")?.focus();
        });
        turn.sourceRow.append(toggle);
    }
}

/** A part of the context line; what came from the previous question is marked, so a wrong guess is visible. */
function contextPart(text, carried) {
    const part = element("span", text);
    if (carried) {
        part.className = "context-carried";
        part.append(element("span", " (z poprzedniego pytania)", "context-carried-note"));
    }
    return part;
}

/** What the last answered question was about: the server keeps no conversation state. */
function previousContext(conversation) {
    const turn = conversation.turns.findLast(turn => turn.contextKnown);
    return turn && (turn.clientId || turn.parameter) ? { klientId: turn.clientId, parametr: turn.parameter } : null;
}

function onEvent(turn, name, data) {
    switch (name) {
        case "kontekst": {
            turn.clientId = data.klientId;
            turn.parameter = data.parametr;
            turn.contextKnown = true;
            if (activeSourceTurn === turn && !turn.excerpt && !clientSelect.value && turn.clientId) {
                openRegulation(turn.clientId);
            }
            const carried = data.przeniesione ?? [];
            const parts = [contextPart("Klient: " + (data.klient || "nie wskazano"), carried.includes("klient"))];
            if (data.parametr) {
                parts.push(contextPart("Temat: " + (parameterLabels[data.parametr] ?? data.parametr),
                    carried.includes("parametr")));
            }
            if (data.miejsce) {
                parts.push(contextPart("Miejsce: " + data.miejsce, false));
            }
            turn.context.replaceChildren(...parts.flatMap((part, index) => index ? [" · ", part] : [part]));
            turn.context.hidden = false;
            break;
        }
        case "zrodla":
            turn.sources = data;
            turn.waiting = false;
            renderTurnSources(turn);
            if (activeSourceTurn === turn) {
                showSources(turn);
            }
            setChatStatus(turn.conversation, "Przygotowywanie odpowiedzi…");
            break;
        case "fakty":
            if (data.sprzeczne) {
                turn.facts.append(element("p", "Regulamin niespójny", "turn-alert"));
            }
            turn.facts.append(factTable([data], turn.clientId));
            // the facts table already lists every place; mark them all in the regulation instead of repeating chips
            turn.sourceRow.hidden = true;
            turn.marks = { clientId: turn.clientId, references: referencesOf(data), label: data.etykieta };
            if (activeSourceTurn === turn && !turn.excerpt && turn.clientId) {
                openRegulation(turn.clientId, turn.marks.references, 0, data.etykieta);
            }
            break;
        case "tekst":
            setChatStatus(turn.conversation, "Odpowiedź w toku…");
            appendAnswer(turn, data.tekst);
            break;
        case "ostrzezenie": {
            const warning = element("p", data.tekst, "turn-alert");
            warning.setAttribute("role", "status");
            turn.context.after(warning);
            break;
        }
        case "blad":
            throw new Error(data.blad || "Nie udało się wygenerować odpowiedzi.");
        case "koniec":
            return true;
    }
    return false;
}

async function receiveEvents(response, turn) {
    if (!response.headers.get("Content-Type")?.startsWith("text/event-stream")) {
        throw new Error("Serwer nie zwrócił strumienia odpowiedzi.");
    }
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = "";
    let eventName = "";
    let dataLines = [];
    try {
        while (true) {
            const { value, done } = await reader.read();
            buffer += decoder.decode(value, { stream: !done });
            const follow = followingChat(turn);
            let delimiter;
            while ((delimiter = /\r\n|\n|\r/.exec(buffer))) {
                if (!done && delimiter[0] === "\r" && delimiter.index === buffer.length - 1) {
                    break;
                }
                const line = buffer.slice(0, delimiter.index);
                buffer = buffer.slice(delimiter.index + delimiter[0].length);
                if (line.startsWith("event:")) {
                    eventName = line.slice(6).replace(/^ /, "");
                } else if (line.startsWith("data:")) {
                    dataLines.push(line.slice(5).replace(/^ /, ""));
                } else if (line === "") {
                    if (dataLines.length && onEvent(turn, eventName, JSON.parse(dataLines.join("\n")))) {
                        if (follow) {
                            scrollToLatestQuestion();
                        }
                        return;
                    }
                    eventName = "";
                    dataLines = [];
                }
            }
            if (follow) {
                scrollToLatestQuestion();
            }
            if (done) {
                throw new Error("Połączenie zostało przerwane przed końcem odpowiedzi.");
            }
        }
    } finally {
        await reader.cancel().catch(() => {});
        reader.releaseLock();
    }
}

async function askQuestion(question, excerpt) {
    const conversation = activeConversation;
    if (!conversation || conversation.status || !question) {
        return;
    }
    if (excerpt) {
        dismissSelectionPrompt();
        if (displayedRegulation?.klientId === excerpt.clientId) {
            renderRegulation(displayedRegulation, [excerpt], 0, false);
        }
        selectTab(chatTab);
    } else {
        questionInput.value = "";
        conversation.draft = "";
    }
    setChatStatus(conversation, "Wyszukiwanie źródeł…");
    const previous = previousContext(conversation);
    const turn = startTurn(question, conversation, excerpt);
    const data = { pytanie: question, klientId: clientSelect.value ? Number(clientSelect.value) : null };
    if (previous && !excerpt) {
        data.poprzedni = previous;
    }
    if (excerpt) {
        data.klientId = excerpt.clientId;
        data.fragment = { pozycja: excerpt.position, tekst: excerpt.text };
        turn.article.focus({ preventScroll: true });
        turn.article.scrollIntoView({ block: "nearest" });
    }
    try {
        const response = await api("pytanie", {
            method: "POST",
            headers: { "Content-Type": "application/json", Accept: "text/event-stream", "X-CRM": "1" },
            body: JSON.stringify(data),
            signal: session.signal
        });
        await receiveEvents(response, turn);
    } catch (error) {
        if (error.name !== "AbortError") {
            const alert = element("p", error.message, "turn-alert");
            alert.setAttribute("role", "alert");
            turn.article.append(alert);
        }
    } finally {
        const follow = followingChat(turn);
        appendAnswer(turn, "", true);
        finishSources(turn);
        if (turn.waiting) {
            turn.waiting = false;
            if (activeSourceTurn === turn) {
                showSources(turn);
            }
        }
        setChatStatus(conversation, "");
        if (follow) {
            scrollToLatestQuestion();
        }
    }
}

byId("question-form").addEventListener("submit", event => {
    event.preventDefault();
    return askQuestion(questionInput.value.trim());
});
selectionForm.addEventListener("submit", event => {
    event.preventDefault();
    if (selectedExcerpt && !selectionSend.disabled) {
        return askQuestion(selectionQuestion.value.trim(), selectedExcerpt);
    }
});
byId("selection-close").addEventListener("click", () => {
    dismissSelectionPrompt();
    regulationText.focus({ preventScroll: true });
});
document.addEventListener("keydown", event => {
    if (event.key === "Escape" && selectedExcerpt) {
        if (selectionForm.contains(document.activeElement)) {
            event.preventDefault();
            regulationText.focus({ preventScroll: true });
        }
        dismissSelectionPrompt();
    }
});
document.addEventListener("pointerdown", event => {
    if (!selectionForm.contains(event.target)) {
        selectingWithMouse = event.pointerType === "mouse" && regulationText.contains(event.target);
        closeSelectionPrompt();
    }
});
document.addEventListener("pointerup", () => {
    if (selectingWithMouse) {
        selectingWithMouse = false;
        showSelectionPrompt();
    }
});
document.addEventListener("pointercancel", () => {
    selectingWithMouse = false;
});
document.addEventListener("selectionchange", () => {
    if (!selectingWithMouse && !selectionForm.contains(document.activeElement)) {
        showSelectionPrompt();
    }
});
regulationText.addEventListener("scroll", () => {
    if (selectedExcerpt && !selectionForm.contains(document.activeElement)) {
        closeSelectionPrompt();
    }
});

for (const tab of [chatTab, factsTab]) {
    tab.addEventListener("click", () => selectTab(tab));
    tab.addEventListener("keydown", event => {
        if (["ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) {
            event.preventDefault();
            const next = event.key === "Home" ? chatTab
                : event.key === "End" ? factsTab
                : tab === chatTab ? factsTab : chatTab;
            selectTab(next);
            next.focus();
        }
    });
}

clientSelect.addEventListener("change", () => {
    switchConversation();
    if (!byId("facts-panel").hidden) {
        loadFacts();
    }
});
for (const button of examples.querySelectorAll("button")) {
    button.addEventListener("click", () => {
        questionInput.value = button.textContent;
        questionInput.focus();
    });
}
byId("retry").addEventListener("click", loadClients);
byId("mark-prev").addEventListener("click", () => showMark(currentMark - 1));
byId("mark-next").addEventListener("click", () => showMark(currentMark + 1));
loadClients();
