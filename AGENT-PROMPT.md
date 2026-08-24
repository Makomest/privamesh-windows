# Prompt: build the PrivaMesh Windows client

Paste into a fresh agent session started in `~/Documents/privamesh-windows`.

---

You are building the Windows desktop client of PrivaMesh, a serverless
end-to-end encrypted messenger already shipping on iOS. This is a port, not a
new product.

## Ground rules

1. **Reuse, do not rewrite.** `~/Documents/privamesh-android` contains
   `core-crypto`, `core-chain` and `core-messaging` as plain JVM Kotlin modules
   with no Android dependencies - about 7 000 lines carrying every wire format.
   Consume them through a Gradle composite build. Copying them creates a second
   implementation that will drift, and a drifted crypto module is a client that
   cannot talk to the phones.
2. **The iOS source in `reference/` is the specification.** Where your code and
   the Swift disagree about a format, the Swift is right: it is what users run.
3. **Never change a wire format.** Prekey bundles, envelopes, padding buckets,
   stealth derivation, contact cards, invite links and safety numbers are live on
   mainnet and shared with two other clients.
4. **The desktop does not use the relay at all.** It creates its own Solana fee
   wallet and pays for each message directly - no subscription, no blind tokens,
   no server of ours in the path. See PORT-PLAN.md §2.5; the code path exists
   already (`GasWalletService`, `MemoTransactionBuilder.send(from:…)`) and is
   switched off on iOS only because that build must contain no cryptocurrency.
5. **Read `PORT-PLAN.md` first.** Stack, phases and the four hard problems are
   there.

## Start here - Phase 0

Prove the reuse before writing anything:

1. Gradle multi-project with a composite build that includes `core-crypto`,
   `core-chain` and `core-messaging` from `../privamesh-android`.
2. A Compose Desktop window that opens and closes cleanly.
3. Run the Android repo's interop vector tests from this project. They must pass
   here exactly as they do there.

If step 3 does not pass, stop and fix the build before going further.

## Then, in order

Storage and identity (SQLDelight + DPAPI) → fee wallet and sending → the
8-second delivery loop → the two-pane UI → orbit on a Canvas → jpackage installer
→ auto-update.

## Layout

Landscape, two panes: contacts/orbit on the left in a resizable column
(280-420 px), conversation on the right. Collapse to one pane below 900 px width.
Minimum window 900×600. Keyboard first: Ctrl+K conversation switcher, Ctrl+N add
contact, Enter sends, Shift+Enter newline, Ctrl+L locks. Persist window size,
position, split and last conversation.

Visual rules come from the phones and are not up for reinterpretation:
**greyscale only, no hue anywhere.** Attention is a white fill, state is a white
stroke, hierarchy is weight, size and label opacity. Do not let a desktop UI
toolkit's default accent colour in.

## Traps, detailed in PORT-PLAN.md §4

- **Installer signing.** Unsigned means SmartScreen blocks it. Plan the
  certificate before release.
- **jpackage does not cross-compile.** The MSI must be built on Windows - use a
  `windows-latest` CI runner if there is no Windows machine.
- **Key storage is weaker than a phone's.** DPAPI protects against another user
  and a copied file, not against malware running as that user. Say so in the UI
  rather than implying parity with the phones.
- **Multi-device.** One account on a phone and a desktop will fight over ratchet
  state. Decide early: separate identity per device (simple, honest) or real
  multi-device (correct, protocol change across all clients). Do not drift into
  it by accident.

## Definition of done for the first milestone

A Windows machine and an iPhone add each other by invite link and exchange
messages in both directions, including a photo and a catch-up after one side was
offline. Safety numbers match on both screens. The full checklist is
PORT-PLAN.md §5.

One thing the UI must get right: the fee wallet is the user's money. Show the
balance, warn before it runs out, say plainly that funding it from an account in
their own name links that identity to everything the wallet pays for, and never
show a message as sent when the transaction failed.

Ask before: changing a wire format, adding a server component, choosing
multi-device semantics, or pulling in a dependency that carries its own crypto.
