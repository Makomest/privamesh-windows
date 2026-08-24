# PrivaMesh for Windows - build plan

A desktop client for Windows: landscape two-pane layout, a real installer, and
full interoperability with the iOS app that is already on the App Store.

The iOS source in `reference/` is the protocol specification. The Kotlin core in
`~/Documents/privamesh-android` is the implementation to reuse.

---

## 1. The decision that shapes everything

The Android port was deliberately built with its protocol layers as **plain JVM
Kotlin, no Android dependencies**:

| Module | Lines | Android deps | Reusable on Windows |
|---|---|---|---|
| `core-crypto` | 2 707 | none | ✅ as-is |
| `core-chain` | 2 199 | none | ✅ as-is |
| `core-messaging` | 2 096 | none | ✅ as-is |
| `core-data` | 962 | Room | ❌ replace |
| `app` (Compose UI) | 9 655 | Android Compose | ⚠️ partly |

**7 002 lines of protocol, chain and messaging logic run on the desktop
unchanged.** That is the entire byte-exact layer: X3DH, Double Ratchet, stealth
addresses, padding, envelopes, transaction assembly, blind tokens, X-Wing.

So the stack picks itself: **Kotlin + Compose Multiplatform (Desktop)**. Anything
else means writing that layer a third time and maintaining three implementations
of a wire format that must agree byte for byte.

### Stack

| Concern | Choice | Why not the alternative |
|---|---|---|
| Language / UI | Kotlin + Compose Multiplatform | Electron ships a browser to draw a chat window and rewrites the crypto layer in JS |
| Reuse | `core-crypto`, `core-chain`, `core-messaging` from the Android repo | Rewriting in C#/WinUI throws away 7 000 tested lines |
| Local store | SQLDelight | Room is Android-only; SQLDelight is the same schema-checked-at-compile-time idea for JVM |
| Secrets at rest | Windows DPAPI via JNA, keyed to the Windows account | A file with a hardcoded key is theatre |
| Packaging | jpackage → MSI + EXE, bundled JRE | No "install Java first" step |
| Signing | Authenticode (EV or OV cert) | Unsigned installers get SmartScreen-blocked |
| Updates | Check a signed manifest, download, verify signature, swap on restart | An app that cannot self-update ages badly |

---

## 2. Landscape layout

The phone layout does not transfer: a 16:9 window with a single column wastes
most of the screen. The desktop app is two panes, like every desktop messenger:

```
┌───────────────────────┬──────────────────────────────────────────────┐
│  orbit / contacts     │  conversation                                │
│  (resizable, 280-420) │  header: name, safety state, actions         │
│                       │                                              │
│  [globe or list]      │  messages                                    │
│  search               │                                              │
│  ─────────────────    │  ──────────────────────────────────────────  │
│  account, quota       │  composer                                    │
└───────────────────────┴──────────────────────────────────────────────┘
```

Decisions that follow from the form factor, not from the phone:

- **The orbit stays, but as the left pane.** It is the product's signature; on a
  wide window it sits in a fixed-width column with the timeline underneath it.
  Below ~900 px window width, collapse to a single pane with a back button.
- **Keyboard first.** Ctrl+K jumps to a conversation, Ctrl+N adds a contact,
  Enter sends, Shift+Enter is a newline, Esc closes a panel, Ctrl+L locks.
- **Window state persists**: size, position, split position, last conversation.
- **Minimum window 900×600.** Below that the two-pane layout stops working.
- **Native niceties users expect**: tray icon with unread count, notifications
  through the Windows toast API, "start with Windows" as an opt-in.

---

## 2.5 Paying for messages: the desktop pays its own way

**No subscription on the desktop, and no relay.** The Windows client creates its
own Solana fee wallet, the user funds it, and each message pays its own network
fee directly. This is a deliberate departure from the phones and it settles
several problems at once.

### Why not carry the subscription across

A phone subscription is proven to the relay with an Apple JWS receipt, and the
monthly budget is metered by Apple's `originalTransactionId`
(`reference/relay/index.ts`). Nothing ties that entitlement to the account, on
purpose - the blind tokens exist so the relay cannot link who pays to who writes.

There is no StoreKit on Windows, so there is no receipt to present and `/issue`
would answer `402`. Carrying the entitlement over would mean binding the
subscription to the account, which is exactly the link the design removes.

### What the desktop does instead

The code path already exists and is switched off on iOS only because the App
Store build must contain no cryptocurrency:

- `GasWalletService` - a throwaway keypair that pays the fee and signs, so the
  user's main wallet never appears on-chain;
- `MemoTransactionBuilder.send(from:to:…)` - direct submission, no relay.

Consequences worth stating plainly:

| | Phones | Windows |
|---|---|---|
| Who pays the fee | our treasury | the user |
| Requires a subscription | yes, past the free tier | no |
| Relay involved | yes, signs every tx | **no, not at all** |
| Cost per message | ours (~$0.0008) | theirs (~$0.0008) |
| Our cost per desktop user | - | **zero** |

A user topping up $5 covers roughly 6 000 messages. The desktop is genuinely
serverless: nothing of ours sits between two people.

### What this obliges the UI to do

- **Show the balance and warn early.** An empty fee wallet means messages stop.
  Warn well before zero, not at the moment of failure.
- **Say how to fund it privately.** Funding from an exchange account in the
  user's own name links that identity to every message the wallet pays for. The
  existing note in `GasWalletService` says this; the desktop has to say it to the
  user, at the moment they are about to fund it.
- **Never silently fall back.** If a send fails for lack of funds, say so in
  those words.
- **Handle fee spikes.** The priority fee is a constant today; under congestion a
  balance that looked fine can stop being enough.

### Distribution follows from this

A desktop app with a funded wallet is a cryptocurrency app. Ship it from
privamesh.org rather than the Microsoft Store: Store policy on crypto is looser
than Apple's but still a moving target, and side-loading on Windows is normal.

Keep the store listings and the site copy consistent about which client does
what - the iOS listing states there is no cryptocurrency in the app, and that
must stay true of the iOS app.

---

## 3. Phases

### Phase 0 - Skeleton and reuse proof (3 days)

Gradle multi-project that consumes the three JVM modules from the Android repo
(composite build or published local artifacts), Compose Desktop window that
starts, and the Android crypto test suite running green in this project. Nothing
is written until the reuse actually compiles here.

Exit: `./gradlew test` runs the interop vectors on Windows and on the dev machine.

### Phase 1 - Storage and identity (1 week)

- SQLDelight schema mirroring `core-data`: contacts, messages, sessions.
- Sealed session state, same construction as `SessionVault` on iOS.
- Recovery phrase and messaging keys wrapped with DPAPI, unwrapped only in memory.
- App passcode with the same KDF and cooldown as the phones.

Exit: create an account, restore from a phrase, keys survive a restart.

### Phase 2 - Fee wallet and sending (1 week)

The desktop pays its own fees (§2.5), so this replaces the relay integration the
phones need:

- generate the fee wallet on first run, store the key like any other secret;
- balance display, funding screen with a QR of the address, low-balance warning;
- direct submission through `MemoTransactionBuilder.send(from:…)`;
- clear failure text when the balance runs out or the network is congested.

Exit: a message sent from Windows, paid by the user's own wallet, arrives on an
iPhone.

### Phase 3 - Delivery loop (4 days)

Desktop has no Doze and no background execution limits, so the iOS approach works
as-is: poll every 8 seconds while the window is open, back off when minimised.

This is the one place the desktop is *easier* than Android, and it should not
inherit Android's compromises. Poll interval, backoff and the stealth window all
come from `core-messaging` already.

Exit: a message sent from an iPhone appears in the Windows client.

### Phase 4 - The two-pane UI (3 weeks)

Conversation list, chat with the same bubble geometry, composer, add contact by
invite link, QR display (and scanning via webcam if present), profile, safety
number screen, key-change banner. Same greyscale rules as the phones: no hue,
attention is a white fill, state is a white stroke.

### Phase 5 - Orbit (1.5 weeks)

Port `OrbitGeometry` (already pure Kotlin in the Android repo) and draw it on a
Compose Canvas sized for the left pane. Mouse drag spins, scroll zooms, hover
shows the name, click opens the conversation.

### Phase 6 - Packaging and installer (1 week)

- jpackage produces an MSI and an EXE with a bundled JRE, app icon, Start-menu
  entry, uninstaller, and per-user install by default (no admin prompt).
- Register the `privamesh://` scheme so invite links open the desktop app.
- Authenticode-sign the binaries and the installer.
- Silent-install switches for anyone deploying it centrally.

**This phase must run on Windows.** jpackage does not cross-compile; a macOS box
cannot produce an MSI. Use a Windows machine or a `windows-latest` CI runner.

### Phase 7 - Updates, polish, release (1 week)

Auto-update against a signed manifest, tray and toast notifications, crash
handling, first-run experience, and the interop checklist below.

**Total: 8-9 weeks** for one developer who knows Kotlin. Compare with 10-14 weeks
for Android, where the crypto layer had to be written from scratch.

---

## 4. What will actually be hard

### 4.1 Signing and SmartScreen

An unsigned installer shows "Windows protected your PC" and most people stop
there. An OV certificate costs a few hundred dollars a year and still needs
reputation to build up; an EV certificate skips the reputation wait but costs
more and needs a hardware token. Budget this before release, not after the first
support email.

### 4.2 Key storage is weaker than on a phone

There is no Secure Enclave. DPAPI ties the wrapped key to the Windows account,
which stops another user on the same machine and a copied file, but not malware
running as that user. That is a real difference from the phones and the app
should not imply otherwise: say plainly that a desktop is a softer target.

### 4.3 One account, several devices

Today the phrase restores an identity but not history, and each device
independently ratchets a conversation. Two devices on one account will fight over
the ratchet state unless they are treated as separate sessions. Decide before
release: either the desktop is a **second, separate contact** (simplest, honest),
or multi-device with per-device keys and a shared identity (correct, and a
protocol change that touches both phones).

Do not let this one drift. It is the difference between "works" and "silently
loses messages".

### 4.4 The user can run out of funds mid-conversation

The desktop pays its own way (§2.5), so the treasury is untouched by it - but the
failure mode moves to the user. An empty fee wallet stops sending, and a fee
spike can empty one that looked comfortable. Warn early, fail loudly, and never
let a message look sent when it was not.

---

## 5. Interop checklist

Before any public build, between a Windows client and an iPhone:

- [ ] add each other by invite link and by QR;
- [ ] both directions initiate a session;
- [ ] 20+ messages including out-of-order delivery;
- [ ] photo each way;
- [ ] one side offline for 10+ messages, then catches up;
- [ ] safety numbers match on both screens;
- [ ] a key change on one side raises the banner on the other;
- [ ] restore the same phrase on Windows and stay reachable at the same nickname.

---

## 6. Repository layout

```
privamesh-windows/
├── app-desktop/         Compose Desktop UI, window, tray, installer config
├── core-desktop-data/   SQLDelight schema, DPAPI-backed secret store
├── packaging/           jpackage config, icons, WiX overrides, signing scripts
├── reference/           iOS source - the protocol specification
└── settings.gradle.kts  composite build pulling core-* from ../privamesh-android
```

Keep the reused modules as a composite build rather than copies. A copy drifts,
and a drifted crypto module is a client that cannot talk to the phones.
