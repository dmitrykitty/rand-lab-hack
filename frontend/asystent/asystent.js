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
        const locations = element("ul");
        for (const value of fact.wartosci) {
            const item = element("li");
            const link = element("button", "", "document-link");
            link.type = "button";
            link.append(element("strong", value.value + " " + fact.jednostka),
                element("span", " · " + value.paragraph + ", pkt " + value.point, "fact-reference"));
            link.addEventListener("click", () => openRegulation(clientId, {
                position: value.position, text: value.text
            }));
            item.append(link);
            locations.append(item);
        }

        const status = row.insertCell();
        if (!fact.wartosci.length) {
            values.textContent = "—";
            status.append(element("span", "brak danych", "fact-status unavailable"));
        } else {
            values.append(locations);
            const distinctValues = new Set(fact.wartosci.map(value => value.value)).size;
            status.append(fact.sprzeczne
                ? element("span", "niespójny (" + distinctValues + " wartości)", "fact-status warning")
                : element("span", "spójny", "fact-status"));
        }
    }
    wrapper.append(table);
    return wrapper;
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
        contractFacts.append(factTable(facts, clientId));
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
}

function renderRegulation(regulation, reference, focusReference = true) {
    const scrollPosition = regulationText.scrollTop;
    closeSelectionPrompt();
    regulationClient.hidden = false;
    regulationClient.textContent = regulation.klient;
    regulationText.hidden = false;
    regulationStatus.textContent = "";
    if (!reference) {
        regulationText.textContent = regulation.tekst;
        regulationText.scrollTop = 0;
        return;
    }

    // The index uses 1-based offsets in the original Java string (UTF-16, like JS).
    const offset = reference.position - 1;
    if (!Number.isInteger(offset) || offset < 0 || !reference.text
        || !regulation.tekst.startsWith(reference.text, offset)) {
        regulationText.textContent = regulation.tekst;
        regulationText.scrollTop = 0;
        regulationStatus.textContent = "Nie można wskazać cytatu w aktualnej treści regulaminu.";
        if (focusReference) {
            regulationText.scrollIntoView({ block: "nearest" });
        }
        return;
    }
    const highlight = element("mark", reference.text, focusReference ? "document-highlight" : "document-selection");
    highlight.tabIndex = -1;
    regulationText.replaceChildren(element("span", regulation.tekst.slice(0, offset)), highlight,
        element("span", regulation.tekst.slice(offset + reference.text.length)));
    if (focusReference) {
        highlight.focus({ preventScroll: true });
        highlight.scrollIntoView({ block: "nearest" });
    } else {
        regulationText.scrollTop = scrollPosition;
    }
}

async function openRegulation(clientId, reference) {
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
    renderRegulation(displayedRegulation, reference);
}

function openSource(turn, source) {
    if (activeSourceTurn !== turn) {
        showSources(turn);
    }
    sourceList.querySelector(".selected")?.classList.remove("selected");
    byId(sourceId(turn, source.numer)).classList.add("selected");
    openRegulation(source.klientId, { position: source.pozycja, text: source.tekst });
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
            openRegulation(turn.clientId || clientSelect.value);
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
    const count = turn?.sources.length ?? 0;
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
    for (const source of turn.sources) {
        const card = element("li", "", "source-card");
        card.id = sourceId(turn, source.numer);
        const heading = element("button", "", "document-link");
        heading.type = "button";
        heading.append(element("span", "[" + source.numer + "]", "source-number"),
            element("span", source.klient));
        heading.addEventListener("click", () => openSource(turn, source));
        const location = source.punkt == null ? source.paragraf : source.paragraf + " · pkt " + source.punkt;
        card.append(heading,
            element("div", location, "source-location"),
            element("p", source.tekst));
        sourceList.append(card);
    }
}

function appendAnswer(turn, chunk, flush = false) {
    let text = turn.pending + chunk;
    turn.pending = "";
    if (!flush) {
        const partial = text.match(/\[\d{0,8}$/);
        if (partial) {
            turn.pending = partial[0];
            text = text.slice(0, partial.index);
        }
    }
    let from = 0;
    for (const match of text.matchAll(/\[(\d{1,8})\]/g)) {
        const number = Number(match[1]);
        const source = turn.sources.find(item => item.numer === number);
        if (!source) {
            continue;
        }
        turn.answer.append(element("span", text.slice(from, match.index)));
        const link = element("a", match[0], "citation");
        link.href = "#" + sourceId(turn, number);
        link.setAttribute("aria-label", "Pokaż źródło " + number);
        link.addEventListener("click", event => {
            event.preventDefault();
            openSource(turn, source);
        });
        turn.answer.append(link);
        from = match.index + match[0].length;
    }
    if (from < text.length) {
        const last = turn.answer.lastElementChild;
        if (last?.tagName === "SPAN") {
            last.textContent += text.slice(from);
        } else {
            turn.answer.append(element("span", text.slice(from)));
        }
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
    openRegulation(clientSelect.value || turns.at(-1)?.clientId);
    scrollToLatestQuestion();
}

function startTurn(question, conversation, excerpt) {
    const article = element("article", "", "turn");
    article.tabIndex = -1;
    const turn = {
        id: nextTurn++, article, question, conversation, clientId: null, sources: [], pending: "", waiting: true,
        excerpt,
        context: element("p", "", "turn-context"),
        facts: element("div"),
        answer: element("div", "", "turn-answer")
    };
    turn.context.hidden = true;
    article.append(element("h2", question, "turn-question"));
    if (excerpt) {
        article.append(element("blockquote", excerpt.text, "turn-excerpt"));
    }
    article.append(turn.context, turn.facts, turn.answer);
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

function onEvent(turn, name, data) {
    switch (name) {
        case "kontekst": {
            turn.clientId = data.klientId;
            if (activeSourceTurn === turn && !turn.excerpt && !clientSelect.value && turn.clientId) {
                openRegulation(turn.clientId);
            }
            const context = ["Klient: " + (data.klient || "nie wskazano")];
            if (data.parametr) {
                context.push("Temat: " + (parameterLabels[data.parametr] ?? data.parametr));
            }
            turn.context.textContent = context.join(" · ");
            turn.context.hidden = false;
            break;
        }
        case "zrodla":
            turn.sources = data;
            turn.waiting = false;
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
            break;
        case "tekst":
            setChatStatus(turn.conversation, "Odpowiedź w toku…");
            appendAnswer(turn, data.tekst);
            break;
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
            renderRegulation(displayedRegulation, excerpt, false);
        }
        selectTab(chatTab);
    } else {
        questionInput.value = "";
        conversation.draft = "";
    }
    setChatStatus(conversation, "Wyszukiwanie źródeł…");
    const turn = startTurn(question, conversation, excerpt);
    const data = { pytanie: question, klientId: clientSelect.value ? Number(clientSelect.value) : null };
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
loadClients();
