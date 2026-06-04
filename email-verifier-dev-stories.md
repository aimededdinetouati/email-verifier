# Email Existence Verifier — Developer Stories

## Context

Build a self-contained Java component that checks whether email addresses exist, using a **no-send SMTP probe** (Method A): resolve the domain's mail server, connect on port 25, run a `MAIL FROM` / `RCPT TO` conversation **without ever sending a message**, and classify the server's reply.

**Public API**

```java
List<EmailResult> verify(List<String> emails);
EmailResult        verify(String email);
```

**Result model**

- `Status` = `VALID | INVALID | RISKY | UNKNOWN`
- `EmailResult { String email; Status status; String reason; }`

**Config** (all with sensible defaults): `port` (25), `connectTimeoutMs`, `readTimeoutMs`, `heloHost`, `mailFrom`, `useStartTls`, `perDomainDelayMs`.

**Scope assumptions (MVP)**
- Existence only — no disposable/role flagging as separate outputs.
- Volume under ~100/day — no heavy concurrency.
- Returns `UNKNOWN` for greylisting (no retry queue) and for providers that won't answer honestly.
- The host running the probe has **outbound port 25 open**, a clean **reverse-DNS (PTR)** record, and a real **`MAIL FROM`** domain. (Infrastructure prerequisite, not code.)

**Suggested build order:** 1 → 2 → 3 → 4 → (5 and 6 in parallel) → 7 → 8 → 9 → 10 → 11 → 12.

---

## STORY-1 — Project setup, result model & config

**Goal:** Stand up the module skeleton and the public types everything else depends on.

**What to do**
- Create the Maven/Gradle module and package structure.
- Define the `Status` enum (`VALID`, `INVALID`, `RISKY`, `UNKNOWN`).
- Define `EmailResult` as an immutable type (record) carrying `email`, `status`, `reason`.
- Define `VerifierConfig` with defaults and a builder: `port=25`, `connectTimeoutMs=5000`, `readTimeoutMs=5000`, `heloHost`, `mailFrom`, `useStartTls=true`, `perDomainDelayMs=0`.
- Define the `EmailVerifier` interface with both `verify` methods; provide a stub implementation that returns `UNKNOWN` for now.

**Acceptance criteria**
- [x] Module compiles and `verify(...)` exists, returning `UNKNOWN` placeholders.
- [x] `Status` and `EmailResult` are public and immutable.
- [x] `VerifierConfig` has documented defaults and can be built with overrides.

**Technical notes**
- Java 17+ `record` for `EmailResult` and config, or Lombok if preferred.
- Keep config immutable; a builder keeps call sites readable.

**Dependencies:** none — **Estimate:** 0.5 d

---

## STORY-2 — Syntax validation

**Goal:** Reject malformed addresses cheaply before any network work.

**What to do**
- Add the Apache Commons Validator dependency.
- Validate each address; if invalid, short-circuit to `INVALID` with reason "invalid syntax" and skip all network steps.
- Extract and normalize the domain (lowercase, trim) for downstream stories.
- (Optional) Convert internationalized domains to ASCII via `java.net.IDN.toASCII`.

**Acceptance criteria**
- [x] Obviously malformed inputs (`foo`, `a@@b`, empty/null) → `INVALID`, with no network call.
- [x] Valid addresses pass through and the domain is extracted correctly.
- [ ] Unit tests cover a spread of valid and invalid samples.

**Technical notes**
- `org.apache.commons.validator.routines.EmailValidator.getInstance().isValid(email)`.
- Domain = substring after the last `@`.

**Dependencies:** STORY-1 — **Estimate:** 0.25 d

---

## STORY-3 — DNS / MX resolution

**Goal:** Find the mail servers responsible for a domain.

**What to do**
- Look up the domain's `MX` records and sort ascending by preference.
- If there are no `MX` records, fall back to the `A`/`AAAA` record (implicit MX, per RFC 5321).
- Distinguish "domain has no mail capability" (NXDOMAIN / no records) → `INVALID`, from "DNS lookup failed/timed out" → `UNKNOWN`.
- Return the ordered list of MX hostnames.

**Acceptance criteria**
- [x] A domain with MX records returns hosts in priority order.
- [x] A domain with only an `A` record falls back to it.
- [x] A non-existent domain → `INVALID` with a clear reason.
- [x] A DNS timeout/error → `UNKNOWN`.

**Technical notes**
- Built-in option: JNDI — `InitialDirContext` with `java.naming.factory.initial=com.sun.jndi.dns.DnsContextFactory`, then `attrs.get("MX")`; each value is `"<preference> <host>"`.
- Cleaner option: dnsjava (`org.xbill.DNS`) with explicit timeouts.
- Strip the trailing dot from resolved hostnames.

**Dependencies:** STORY-2 — **Estimate:** 0.5 d

---

## STORY-4 — Core SMTP probe

**Goal:** The heart of the component — talk SMTP to the MX and capture its verdict on an address.

**What to do**
- Connect a socket to the first MX host on the configured port with the connect timeout; on connection failure, try the next MX in order.
- Read the `220` greeting (read timeout). No greeting → `UNKNOWN`.
- Send `EHLO <heloHost>` and read the multi-line reply (lines `250-...` continue, `250 ...` ends). Fall back to `HELO` if `EHLO` is rejected.
- Send `MAIL FROM:<configured mailFrom>`; expect `250`.
- Send `RCPT TO:<target address>` and capture the reply code/line — this is the answer.
- Send `QUIT`. **Never send `DATA`.**
- Hand the raw `RCPT TO` reply to the classifier (STORY-7).

**Acceptance criteria**
- [x] Against a test SMTP server, a known-good address yields `250` and a known-bad yields `550`.
- [x] Multi-line `EHLO` replies are parsed correctly.
- [x] `DATA` is never sent (verified in tests).
- [x] A connection failure to one MX falls through to the next.

**Technical notes**
- `Socket` + UTF-8 `BufferedReader`/`BufferedWriter`; SMTP lines terminate with `\r\n`.
- Reply reader: keep reading lines until the 4th character is a space (`-` means "more lines follow").
- `socket.setSoTimeout(readTimeoutMs)`; set connect timeout via `socket.connect(addr, connectTimeoutMs)`.

**Dependencies:** STORY-3 — **Estimate:** 1.5–2 d

---

## STORY-5 — STARTTLS support

**Goal:** Optionally encrypt the probe connection, configurable on/off.

**What to do**
- After `EHLO`, if the reply advertises `STARTTLS` and `config.useStartTls` is true: send `STARTTLS`, expect `220`, upgrade the existing socket to TLS, run the handshake, then re-issue `EHLO` over the encrypted stream.
- Be tolerant: if STARTTLS isn't advertised, or the upgrade fails, fall back to plaintext and continue (or abort per a config flag).

**Acceptance criteria**
- [ ] With `useStartTls` on and a STARTTLS-capable test server, the probe completes over TLS.
- [ ] If the server doesn't advertise STARTTLS, the probe still completes in plaintext.
- [ ] A failed TLS handshake degrades to `UNKNOWN` rather than crashing.

**Technical notes**
- Wrap the socket: `((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(socket, host, port, true)`, then `startHandshake()`.
- Recreate the reader/writer on the new SSL streams.
- Lenient certificate/host verification is acceptable here — we're probing, not transmitting secrets.

**Dependencies:** STORY-4 — **Estimate:** 0.5 d

---

## STORY-6 — Catch-all detection

**Goal:** Avoid reporting dead mailboxes as `VALID` on accept-all domains.

**What to do**
- In the same SMTP session, issue an additional `RCPT TO` for a random, certainly-nonexistent local part at the same domain (e.g. `no-such-<uuid>@domain`).
- If that fake address is also accepted (`250`), flag the domain as catch-all.
- Cache the catch-all verdict per domain for the duration of a batch to avoid re-probing.

**Acceptance criteria**
- [x] On a catch-all test domain, a real address resolves to `RISKY` (unverifiable), not `VALID`.
- [x] On a normal domain, the fake address is rejected and the real address still resolves to `VALID`.
- [ ] The catch-all result is reused for repeated domains within one batch.

**Technical notes**
- Generate the fake local part with a UUID/timestamp to avoid accidental real matches.
- Reuse the open session to save a round trip.
- A simple `Map<String, Boolean>` domain cache is enough.

**Dependencies:** STORY-4 — **Estimate:** 0.5 d

---

## STORY-7 — Result classification

**Goal:** Turn the SMTP reply code plus catch-all status into the final `Status` with a reason.

**What to do**
- Map outcomes in one place:
  - `250` / `251` accepted, not catch-all → `VALID`
  - `250` accepted, catch-all → `RISKY`
  - `550` / `551` / `553` / `554` → `INVALID`
  - `450` / `451` / `452` / `421` (greylist/temporary) → `UNKNOWN` (MVP: no retry)
  - connection failure / timeout / no greeting → `UNKNOWN`
- Attach a human-readable reason ("mailbox not found (550)", "greylisted (451)", "catch-all domain", etc.).

**Acceptance criteria**
- [x] Each code class maps to the documented `Status` and reason.
- [x] Catch-all overrides a `250` to `RISKY`.
- [ ] Unit tests cover representative codes.

**Technical notes**
- A single `classify(int code, boolean catchAll)` method keeps the mapping easy to tune later.

**Dependencies:** STORY-4, STORY-6 — **Estimate:** 0.5 d

---

## STORY-8 — Batching & throttling

**Goal:** Process a list without hammering any single server, preserving order.

**What to do**
- Implement `verify(List<String>)` to iterate addresses, grouping by domain so one connection and one catch-all check per domain can be reused.
- Add a small configurable delay between probes to the same domain; optionally a tiny bounded thread pool, though sequential is fine at this volume.
- Return one result per input, in the original order.

**Acceptance criteria**
- [ ] A list returns exactly one result per input, in order.
- [ ] Repeated domains don't open redundant connections or re-run catch-all.
- [ ] The per-domain delay is configurable.

**Technical notes**
- Group by domain → probe → map results back to original positions.
- `Thread.sleep(perDomainDelayMs)` between same-domain probes; if threading, use a bounded `ExecutorService` and an order-preserving collector.

**Dependencies:** STORY-4, STORY-6, STORY-7 — **Estimate:** 0.25 d

---

## STORY-9 — Error handling, timeouts & logging

**Goal:** Make every failure degrade to a clean `UNKNOWN`, never crash, and stay observable.

**What to do**
- Enforce connect and read timeouts on the socket.
- Wrap all network/parse exceptions into `UNKNOWN` with a reason; no raw exception escapes `verify`.
- Add SLF4J logging: per-address outcome at DEBUG, errors at WARN. Consider masking the local part in logs for privacy.

**Acceptance criteria**
- [ ] A dead/blackholed host resolves to `UNKNOWN` within the timeout, with no exception escaping.
- [ ] Logs carry enough detail to diagnose a misclassification.
- [ ] There is no unhandled exception path out of `verify`.

**Technical notes**
- `try/finally` to always close sockets.
- SLF4J API; optionally mask everything before `@` in logged addresses.

**Dependencies:** STORY-4 — **Estimate:** 0.5 d

---

## STORY-10 — Tests

**Goal:** Prove the parser and classifier behave without depending on the live internet.

**What to do**
- Unit-test: syntax validation, MX parsing, the multi-line reply reader, the classifier mapping, and catch-all logic.
- Integration-test against an embedded SMTP server scripted to return `250` / `550` / `4xx` / catch-all behaviors.
- Add a small opt-in live test (disabled by default) hitting a couple of real domains.

**Acceptance criteria**
- [ ] Core logic is covered by unit tests; CI passes with no network access.
- [ ] Embedded-server scenarios assert each of `VALID` / `INVALID` / `RISKY` / `UNKNOWN`.
- [ ] A test asserts `DATA` is never sent.
- [ ] The live test is tagged and skippable.

**Technical notes**
- GreenMail (`com.icegreen:greenmail`) or a hand-rolled fake socket server returning scripted lines.
- JUnit 5; inspect the fake server's received commands to assert no `DATA`.

**Dependencies:** STORY-4 through STORY-9 — **Estimate:** 1–1.5 d

---

## STORY-11 — Real-world sanity check & tuning

**Goal:** Validate behavior against real providers and set sane defaults.

**What to do**
- Assemble a labeled sample: known-valid, known-invalid, Gmail, Outlook, a catch-all domain, a greylisting domain.
- Run the verifier, compare against expectations, and tune `connectTimeoutMs`, `readTimeoutMs`, `heloHost`, `mailFrom`, and the per-domain delay.
- Document the observed behavior per provider — especially which return `UNKNOWN`/`RISKY` by design.

**Acceptance criteria**
- [ ] Known-bad and typo'd addresses are correctly `INVALID`.
- [ ] Big-provider results land on `UNKNOWN`/`RISKY` as expected and are documented (not treated as bugs).
- [ ] Defaults are adjusted and recorded.

**Technical notes**
- This story only produces meaningful results if the running host has **port 25 open**, a **clean PTR record**, and a valid **`MAIL FROM`** domain — otherwise results are skewed. Confirm before starting.

**Dependencies:** STORY-10 — **Estimate:** 1 d

---

## STORY-12 — Docs & handoff

**Goal:** Make the component usable by the integrating team.

**What to do**
- Write a README: what it does; the four statuses and what each means (stressing that `UNKNOWN`/`RISKY` are expected outcomes); config options and defaults; the port-25 / PTR / `MAIL FROM` infrastructure prerequisites; and a short usage snippet.
- State the explicit MVP scope: no greylist retry, `UNKNOWN` on unanswerable providers.

**Acceptance criteria**
- [ ] A new developer can configure and call the component from the README alone.
- [ ] Statuses and infrastructure prerequisites are clearly documented.

**Dependencies:** STORY-1 through STORY-11 — **Estimate:** 0.25 d

---

## Summary

| ID | Story | Estimate |
|----|-------|----------|
| 1 | Project setup, result model & config | 0.5 d |
| 2 | Syntax validation | 0.25 d |
| 3 | DNS / MX resolution | 0.5 d |
| 4 | Core SMTP probe | 1.5–2 d |
| 5 | STARTTLS support | 0.5 d |
| 6 | Catch-all detection | 0.5 d |
| 7 | Result classification | 0.5 d |
| 8 | Batching & throttling | 0.25 d |
| 9 | Error handling, timeouts & logging | 0.5 d |
| 10 | Tests | 1–1.5 d |
| 11 | Real-world sanity check & tuning | 1 d |
| 12 | Docs & handoff | 0.25 d |
| | **Total** | **~6–9 dev-days** |
