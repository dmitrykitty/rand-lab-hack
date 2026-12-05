"""Verify SSE through nginx with disposable test accounts on an imported RAG stack."""

import argparse
import json
import secrets
from time import perf_counter
from urllib.request import Request

from tests.contract.check_contract import Backend, create_test_accounts

ROOT_PATH = "/asystent/api"
HEADERS = {"Content-Type": "application/json", "Accept": "text/event-stream", "X-CRM": "1"}
FACT_QUESTION = "Jaki jest czas reakcji na zgłoszenie?"


def question(text, client_id, previous=None):
    body = {"pytanie": text, "klientId": client_id}
    if previous:
        body["poprzedni"] = previous
    return json.dumps(body).encode()


def request_json(backend, path, status, *, account=None, data=None, headers=None):
    actual_status, payload = backend.raw(path, ROOT_PATH + path, account=account, data=data, headers=headers)
    assert actual_status == status, f"{path}: expected HTTP {status}, got {actual_status}"
    body = json.loads(payload)
    if status >= 400:
        assert body["kod"] == status and body["blad"], f"{path}: expected JSON error"
    return body


def stream(backend, text, client_id, previous=None):
    req = Request(backend.url + ROOT_PATH + "/pytanie", data=question(text, client_id, previous), headers=HEADERS)
    events = []
    start = perf_counter()
    with backend.client("t-admin").open(req, timeout=180) as response:
        assert response.headers.get_content_type() == "text/event-stream"
        event_name = None
        data = []
        for raw_line in response:
            line = raw_line.decode("utf-8").rstrip("\r\n")
            if line.startswith("event:"):
                event_name = line[6:].lstrip(" ")
            elif line.startswith("data:"):
                data.append(line[5:].removeprefix(" "))
            elif not line and data:
                body = json.loads("\n".join(data))
                assert event_name != "blad", f"Model failed during stream: {body['blad']}"
                events.append((event_name, body, perf_counter() - start))
                event_name = None
                data = []
    return events


def follow_up(backend, clients):
    """Stage G2: the page sends what the previous answer was about; the server carries the client or the topic."""
    names = {client["nazwa"]: client["id"] for client in clients}
    first, second = names.get("Pensjonat Jakubowski s.c."), names.get("Hydronet s.c.")
    assert first and second, "The follow-up scenario needs the full import (Pensjonat Jakubowski, Hydronet)"
    steps = [
        ("Termin reklamacji u Pensjonatu Jakubowski?", first, "COMPLAINT_DEADLINE_DAYS", []),
        ("A okres wypowiedzenia?", first, "NOTICE_PERIOD_MONTHS", ["klient"]),
        ("A dla Hydronet s.c.?", second, "NOTICE_PERIOD_MONTHS", ["parametr"]),
        ("Kto rozstrzyga spory?", None, None, []),
    ]
    previous = None
    for text, client_id, parameter, carried in steps:
        events = stream(backend, text, None, previous)
        context = events[0][1]
        assert events[0][0] == "kontekst", text
        actual = (context["klientId"], context["parametr"], context["przeniesione"])
        assert actual == (client_id, parameter, carried), f"{text}: {actual}"
        if parameter:
            assert "fakty" in [name for name, _, _ in events], f"{text}: expected facts"
        previous = {"klientId": context["klientId"], "parametr": context["parametr"]}
    print("Follow-up questions: client and topic carried over as expected.")


def check(backend, open_question):
    password = secrets.token_urlsafe(24)
    create_test_accounts(backend.project, password)
    for login in ("t-admin", "t-prac"):
        result = backend.api(f"login {login}", login, "logowanie", login=login, haslo=password)
        assert result.get("kod") == 200, f"Could not log in as {login}"

    clients = request_json(backend, "/klienci", 200, account="t-admin")
    scoped = request_json(backend, "/klienci", 200, account="t-prac")
    scoped_ids = {client["id"] for client in scoped}
    outside = [client["id"] for client in clients if client["id"] not in scoped_ids]
    assert outside, "The fixture needs a client outside the employee's scope"
    hidden_id = outside[0]
    payload = question(FACT_QUESTION, hidden_id)
    request_json(backend, "/pytanie", 401, data=payload, headers=HEADERS)
    request_json(backend, "/pytanie", 403, account="t-admin", data=payload,
                 headers={"Content-Type": "application/json", "Accept": "text/event-stream"})
    request_json(backend, "/pytanie", 404, account="t-prac", data=payload, headers=HEADERS)
    request_json(backend, f"/fakty?klientId={hidden_id}", 404, account="t-prac")
    request_json(backend, "/pytanie", 400, account="t-admin", data=b"{", headers=HEADERS)

    fact_client_id = None
    expected_fact = None
    for client in clients:
        params = request_json(backend, f"/fakty?klientId={client['id']}", 200, account="t-admin")
        assert len({param["parametr"] for param in params}) == len(params) == 8
        for param in params:
            values = {row["value"] for row in param["wartosci"]}
            assert param["sprzeczne"] == (len(values) > 1)
            if param["parametr"] == "RESPONSE_TIME_HOURS" and values:
                fact_client_id = client["id"]
                expected_fact = param
        if expected_fact:
            break
    assert expected_fact, "No response-time facts found. Check that the regulation index is ready."

    facts = stream(backend, FACT_QUESTION, fact_client_id)
    assert [name for name, _, _ in facts] == ["kontekst", "zrodla", "fakty", "tekst", "koniec"]
    assert facts[0][1]["klientId"] == fact_client_id
    assert facts[1][1] and all(source["klientId"] == fact_client_id for source in facts[1][1])
    assert facts[2][1] == expected_fact
    print(f"Fact: first text {facts[3][2]:.3f}s, completed {facts[-1][2]:.3f}s")

    follow_up(backend, clients)

    generated = stream(backend, open_question, fact_client_id)
    names = [name for name, _, _ in generated]
    chunks = [elapsed for name, body, elapsed in generated if name == "tekst" and body["tekst"]]
    warning = ["ostrzezenie"] if "ostrzezenie" in names else []  # weak match (stage G1) is allowed
    assert names == ["kontekst", "zrodla", *warning, *["tekst"] * len(chunks), "koniec"], names
    assert generated[1][1], "Open question must retrieve sources"
    assert len(chunks) > 1 and chunks[0] < chunks[-1], "Expected incremental model output"
    print(f"Open question: sources {generated[1][2]:.3f}s, first text {chunks[0]:.3f}s, "
          f"completed {generated[-1][2]:.3f}s ({len(chunks)} chunks)")
    print("SSE event order, facts, scope and JSON 400/401/403/404 verified.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:8081")
    parser.add_argument("--project", required=True, help="Disposable Compose project to seed with test accounts")
    parser.add_argument("--open-question", default="Co oznacza siła wyższa w regulaminie?")
    args = parser.parse_args()
    check(Backend(args.url.rstrip("/"), args.project), args.open_question)


if __name__ == "__main__":
    main()
