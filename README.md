# Email Existence Verifier

A self-contained Java component that checks whether email addresses exist using a **no-send SMTP probe** — it connects to the domain's mail server, runs the SMTP handshake up to `RCPT TO`, and classifies the server's reply. **No email is ever sent.**

## Verification Flow

```
  ┌──────────────┐
  │  Input email  │
  └──────┬───────┘
         │
    1. Syntax check (Commons Validator)
         │
         ├─ invalid ──────────► INVALID  "invalid syntax"
         │
    2. Extract & normalize domain
         │
    3. DNS / MX resolution (dnsjava)
         │
         ├─ NXDOMAIN / no MX+A ► INVALID  "domain has no mail capability"
         ├─ DNS timeout ────────► UNKNOWN  "DNS lookup timed out"
         │
    4. SMTP probe (connect → EHLO → MAIL FROM → RCPT TO)
         │
         ├─ no server responded ► UNKNOWN  "No SMTP server responded"
         │
    5. Catch-all detection (probe fake address in same session)
         │
    6. Classify RCPT TO reply
         │
         ├─ 250 + not catch-all ► VALID   "mailbox accepted (250)"
         ├─ 250 + catch-all ────► RISKY   "catch-all domain"
         ├─ 550/551/553/554 ────► INVALID "mailbox not found (550)"
         └─ 450/451/452/421 ────► UNKNOWN "greylisted (451)"
```

## Statuses

| Status    | Meaning |
|-----------|---------|
| `VALID`   | The mailbox exists and the server confirmed it. |
| `INVALID` | Bad syntax, non-existent domain, or the server rejected the address. |
| `RISKY`   | The server accepted the address, but it's a catch-all domain — existence can't be confirmed. |
| `UNKNOWN` | DNS failure, connection timeout, greylisting, or an uncooperative server. This is an **expected** outcome for many large providers. |

## Usage

```java
// Default config
EmailVerifier verifier = new EmailVerifier();
EmailResult result = verifier.verify("[email protected]");

System.out.println(result.status()); // VALID, INVALID, RISKY, or UNKNOWN
System.out.println(result.reason()); // "mailbox accepted (250)"

// Custom config
VerifierConfig config = VerifierConfig.builder()
        .port(25)
        .connectTimeoutMs(3000)
        .readTimeoutMs(3000)
        .heloHost("mail.yourdomain.com")
        .mailFrom("[email protected]")
        .useStartTls(true)
        .perDomainDelayMs(500)
        .build();

EmailVerifier customVerifier = new EmailVerifier(config);
```

## Example Output

Here is a real-world response from the verifier running against various providers (showing valid inboxes, missing inboxes, DNS failures, and anti-spam blocks):

```text
Starting Email Verification...
===============================

Verifying: aimadeddinetouati@gmail.com
  Status: VALID
  Reason: mailbox accepted (250)
-------------------------------
Verifying: xyzaimedxyz9999whyisthatinvalid@gmail.com
  Status: INVALID
  Reason: mailbox not found (550)
-------------------------------
Verifying: aimededdinetouati@proton.me
  Status: VALID
  Reason: mailbox accepted (250)
-------------------------------
Verifying: koussaila.benabdelouahab@a-tdd.net
  Status: UNKNOWN
  Reason: No SMTP server responded
-------------------------------
Verifying: test@gmail.com
  Status: INVALID
  Reason: mailbox not found (550)
-------------------------------
Verifying: nonexistent@thisdomaindoesnotexist.xyz
  Status: INVALID
  Reason: Domain does not exist (NXDOMAIN)
-------------------------------
Verifying: admin@microsoft.com
  Status: UNKNOWN
  Reason: Blocked by anti-spam (IP/hostname) - 550 5.7.1 Service unavailable, Client host [105.110.198.210] blocked using Spamhaus. To request removal from this list see https://www.spamhaus.org/query/ip/105.110.198.210 AS(1450) [DM2PEPF00003FC8.namprd04.prod.outlook.com 2026-06-04T08:36:37.919Z 08DEC05793C0CEF5]
-------------------------------
```

## Configuration

| Option | Default | Description |
|--------|---------|-------------|
| `port` | 25 | SMTP port to connect to |
| `connectTimeoutMs` | 5000 | TCP connection timeout |
| `readTimeoutMs` | 5000 | SMTP reply read timeout |
| `heloHost` | `localhost` | Hostname sent in EHLO/HELO |
| `mailFrom` | `probe@localhost` | Sender address in MAIL FROM |
| `perDomainDelayMs` | 0 | Delay between probes to the same domain |

## Infrastructure Prerequisites

> **The host running the probe must have:**
> - **Outbound port 25 open** (many cloud providers block it by default)
> - A clean **reverse-DNS (PTR) record**
> - A real, resolvable **MAIL FROM domain**
>
> Without these, most mail servers will reject the probe or return misleading results.

## Project Structure

```
src/main/java/com/example/emailverifier/
│
├── EmailVerifier.java               ← Orchestrator: syntax → DNS → probe → classify
│
├── model/                           ── Data types & config
│   ├── EmailResult.java             ← Final result (email + status + reason)
│   ├── EmailStatus.java             ← Enum: VALID, INVALID, RISKY, UNKNOWN
│   └── VerifierConfig.java          ← Builder-pattern configuration
│
├── dns/                             ── DNS resolution layer
│   ├── DnsResolver.java             ← MX / A / AAAA resolution via dnsjava
│   └── DnsException.java            ← Typed exception for DNS failures
│
└── smtp/                            ── SMTP probe layer
    ├── SmtpProber.java              ← SMTP conversation: EHLO → MAIL FROM → RCPT TO → QUIT
    ├── SmtpReply.java               ← Parsed SMTP reply (code + lines)
    └── ProbeResult.java             ← RCPT TO reply + catch-all flag

src/test/java/com/example/emailverifier/
│
├── EmailVerifierClassifyTest.java   ← Unit: classification logic
├── EmailVerifierSyntaxTest.java     ← Unit: syntax validation + domain extraction
│
├── smtp/
│   └── SmtpReplyParserTest.java     ← Unit: multi-line SMTP reply parser
│
└── integration/
    ├── FakeSmtpServer.java          ← Helper: scripted fake SMTP server
    ├── ValidEmailIntegrationTest.java   ← 250 → VALID
    ├── InvalidEmailIntegrationTest.java ← 550 → INVALID
    └── CatchAllIntegrationTest.java     ← catch-all → RISKY
```

## Build & Test

```bash
./gradlew test
```

All tests run against localhost with no network access required.
