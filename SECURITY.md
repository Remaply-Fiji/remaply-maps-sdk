# Security policy

## Reporting a vulnerability

Please **do not** open a public issue for a security problem.

Report it privately through GitHub:
[Security › Report a vulnerability](https://github.com/Remaply-Fiji/remaply-maps-sdk/security/advisories/new).
Include the SDK version, the platform (Android or iOS), and steps to reproduce.

We acknowledge reports within 3 working days and aim to ship a fix for confirmed issues within 30
days, sooner for critical ones. We credit reporters in the release notes unless you ask us not to.

## Supported versions

Before 1.0, only the latest minor release (0.x) gets security fixes.

## Scope

In scope: this repository's code (the Kotlin core, the Android and iOS libraries, the release
scripts and workflows) and the released artifacts (JitPack builds, `RemaplyCore.xcframework.zip`).

Out of scope here, report them the same way and we will route them: the Remaply Platform API and
Remaply Console.

## API keys

The SDK uses **publishable** keys (`rmp_pk_...`). They ship inside apps and can be extracted, so
they are not secrets: restrict them to your apps and scopes, and set quotas, in Remaply Console. See
[docs/api-key.md](docs/api-key.md). The SDK refuses to send secret keys (`rmp_sk_...`).

If you find a **secret** key, or a publishable key that is not yours, in this repository or in a
released artifact, report it as above.
