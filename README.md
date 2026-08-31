# privamesh-windows

Working folder for the Windows desktop client of PrivaMesh.

No code yet - this holds the plan and the specification material.

## What's here

| Path | What it is |
|---|---|
| `PORT-PLAN.md` | The plan: stack, landscape layout, phases, installer, and the four hard problems |
| `AGENT-PROMPT.md` | Ready-to-paste prompt to start the work in a fresh agent session |
| `reference/swift-core/` | iOS crypto, protocol and chain code - **the specification** |
| `reference/swift-models/` | `Contact` and `ChatMessage`, the store schema |
| `reference/relay/` | The Cloudflare Worker the desktop talks to (no secrets) |
| `reference/docs/` | Whitepaper |

## The short version

The Android port keeps its protocol layers as plain JVM Kotlin with no Android
dependencies: `core-crypto`, `core-chain` and `core-messaging`, about **7 000
lines**. Those run on the desktop unchanged, which decides the stack - Kotlin with
Compose Multiplatform - and cuts the work roughly in half compared with Android.

What is actually new: a landscape two-pane layout, a desktop storage layer
(SQLDelight instead of Room), Windows key protection (DPAPI instead of Keystore),
packaging (jpackage producing a signed MSI with a bundled JRE), and a different
payment model.

**The desktop pays its own way.** No subscription, and no relay in the path at
all: the client creates a Solana fee wallet, the user funds it, and each message
pays its own network fee (~$0.0008, so about 6 000 messages for $5). A phone
subscription cannot carry over - it is proven with an Apple receipt that does not
exist on Windows - and binding it to the account would undo the unlinkability the
blind tokens are there to provide. See PORT-PLAN.md §2.5.

**Estimate: 8-9 weeks** for one Kotlin developer.

One thing the desktop makes easier rather than harder: there is no Doze and no
background execution limit, so the simple 8-second polling loop from iOS works
as-is. Android's delivery compromise does not need to be inherited.

## First step

Read `PORT-PLAN.md`, then Phase 0: prove the Android core modules compile and
their interop vector tests pass inside this project. Everything else builds on
that.

## Note on the reference

`reference/` is a snapshot from `~/Documents/PrivaMesh-Release` at iOS v1.1. The
Kotlin core is **not** copied here on purpose - it is consumed from
`~/Documents/privamesh-android` as a composite build, so it cannot drift.

## License

[MIT](LICENSE). Use it, fork it, ship it, sell it. Keep the copyright notice.

The licence covers the code in this repository. It is not permission to use the
name PrivaMesh or the logo for a fork. `reference/swift-core/` is a read-only
snapshot of the iOS client, under the same licence:
https://github.com/Makomest/PrivaMesh

One file is not ours: `packaging/sfx/7z.sfx` is the self-extracting stub from
the official 7-Zip release, redistributed under its own terms and documented,
with its hash, in `packaging/sfx/README.md`.
