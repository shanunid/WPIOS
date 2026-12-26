# WPIOS Theme Catalog Signing, Transport & SSRF Specification (DEFERRED / DISABLED)

- **Status:** `DOCUMENTATION ONLY — DEFERRED`
- **Current Release Enforcement:** `ThemeManifestContract.REMOTE_CATALOG_ENABLED = false`. `:theme-catalog` ships **zero** active HTTP clients, declares **zero** `INTERNET` permission, and rejects any manifest containing `remoteCatalogUrl` with `ErrorCode.THEME_REMOTE_DISABLED`.
- **Placeholders (never populate without explicit approval):**
  - `[THEME_CATALOG_BASE_URL]`
  - `[CATALOG_SIGNING_PUBKEY_ED25519]`

## 1. Ed25519 Signature Format & Canonicalization

- **Algorithm:** Ed25519 detached signature (RFC 8032), `64` raw bytes encoded as unpadded base64url in `X-Wpios-Signature-Ed25519`.
- **Domain Separation:** Prepend ASCII literal prefix before hashing/signing so signatures cannot be replayed across endpoints:
  - Catalog index: `wpios-theme-catalog-v1\n` + canonical bytes
  - Theme ZIP archive: `wpios-theme-pack-v1\n` + raw `pack.zip` bytes (and `manifest.json` SHA-256 bound inside)
- **Canonical JSON vs Raw Bytes:**
  - Verify signature over **exact raw UTF-8 response bytes** OR **RFC 8785 (JSON Canonicalization Scheme / JCS)** output before deserializing with `strictJson` (`ignoreUnknownKeys = false`).
  - Never verify a signature after re-serializing untrusted JSON through a non-JCS encoder.
- **Zero TOFU (Trust On First Use):**
  - Client validates strictly against compiled-in `[CATALOG_SIGNING_PUBKEY_ED25519]`.
  - Reject any embedded/in-band `publicKey` field inside JSON responses or ZIP packs.
  - On signature failure, emit `ErrorCode.THEME_SIGNATURE_INVALID` and keep the active local theme untouched.
- **Key Rotation (when ever activated):**
  - Offline root key signs a key-rotation record binding `oldKeyId`, `newPubKeyEd25519`, `validFrom`, and `validUntil` with overlap window. Never accept self-signed key rotation.

## 2. Anti-Rollback & Freshness

- Persist `lastVerifiedCatalogVersion` inside controller-private `noBackupFilesDir`.
- Reject any index where `catalogVersion < lastVerifiedCatalogVersion` (allow `==` only if identical `sha256` hash).
- Enforce `issuedAt <= now + 5 minutes` (clock-skew tolerance) and `now <= expiresAt`, with `expiresAt - issuedAt <= 30 days`.
- Reject backward clock rollback heuristically by tracking `lastVerifiedServerTime`.
- Bind every downloaded `pack.zip` by exact lowercase 64-char SHA-256 (`packSha256`) and exact byte length (`<= 16 MiB`) verified before passing bytes to `ThemeZipCodec.importFromBytes`.

## 3. Transport Security, CT & `API 30–35` Gap Mitigation

- **`network_security_config.xml` (already enforced in `:app`):**
  - `cleartextTrafficPermitted="false"` on `<base-config>`.
  - `<certificates src="system" />` only — do **not** trust user-installed CAs in release builds.
- **Certificate Transparency (CT):**
  - Android `17` (`targetSdk 37`) enables Certificate Transparency by default via platform/network config.
  - **API `30–35` CT gap:** Older supported devices (`minSdk 30` through API `35`) do NOT automatically enforce platform CT on arbitrary HTTPS stacks. When remote fetching is ever activated, mitigate by **explicitly enabling platform CT where supported** and adding a verified CT verification layer (or Google Play/Conscrypt update check + explicit pinned backup SPKI hashes with documented rotation) rather than silently disabling TLS checks.
  - Never install permissive `TrustManager` or `HostnameVerifier`, and never bypass TLS validation on API `30–35`.

## 4. SSRF & Redirect Hardening

Before opening any future outbound connection:
1. Enforce `scheme == "https"` and `port == 443` only; reject embedded userinfo (`user:pass@host`).
2. Match hostname strictly against `[THEME_CATALOG_BASE_URL]` host allowlist (IDNA ASCII-canonicalized, lowercase).
3. Resolve DNS immediately before connecting and reject **all** non-public IP addresses across every returned `A`/`AAAA` record:
   - Loopback (`127.0.0.0/8`, `::1`)
   - Private RFC 1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`)
   - Link-local & cloud metadata (`169.254.0.0/16`, `fe80::/10`)
   - CGNAT (`100.64.0.0/10`), multicast, unspecified (`0.0.0.0/8`, `::`), IPv6 ULA (`fc00::/7`), and IPv4-mapped IPv6 (`::ffff:0:0/96`) encapsulating any disallowed IPv4 range.
   - Connect directly to the validated resolved IP (or pin resolver) to avoid DNS-rebinding TOCTOU.
4. **Redirects:** Disable automatic redirects; re-run steps 1–3 on every `Location` hop (max `3` hops; reject cross-origin redirects to non-allowlisted CDN hosts).
5. **Resource caps:** Connect timeout `<= 10s`, read timeout `<= 15s`, max index response `<= 256 KiB`, max ZIP pack `<= 16 MiB`.

## 5. Runtime Asset Security Floor (Already Active Locally)

Remote activation must pass the exact same `ThemeZipCodec` and `ThemeAssetValidator` pipeline already enforced for local imports:
- Strict allowlist: `manifest.json` + static `PNG`/`WebP` (pixel cap `4096×4096`, `16 MP`) + `TTF`/`OTF` (`8 MiB`, SFNT directory/non-overlap/`head` magic/no trailing polyglot).
- Reject `.dex`, `.apk`, `.jar`, `.so`, `.vdex`, `.odex`, `.wasm`, `.svg`, `.html`, `.xml`, scripts, symlinks, duplicate entries, Unicode normalization zip-slip, and zip bombs.
- Zero dynamic code loading (`DexClassLoader`, remote `System.load`, JS/script engines).
