# WPIOS Design System

Three-layer token architecture implemented in `app/src/main/java/com/mbios/line/ui/theme/Tokens.kt` and wired via `WpiosTheme` (`Theme.kt`).

## 1. Layer Architecture

```text
WpiosPrimitives (raw colors, spacing, radii, strokes)
        ↓
WpiosSemanticColors (Light & Dark purpose aliases)
        ↓
WpiosComponentTokens (card padding, badge radius, min touch target)
```

- **Primitive (`WpiosPrimitives`)**: iOS-inspired azure blue ramp (`Blue50`–`Blue950`), teal ramp, slate neutral ramp, semantic feedback ramps (`Green`, `Amber`, `Red`), spacing (`4`–`32 dp`), radii (`8`–`24 dp`), `MinTouchTarget = 48.dp`.
- **Semantic (`WpiosSemanticColors`)**: `canvas`, `card`, `cardMuted`, `accent`, `onAccent`, `accentContainer`, `onAccentContainer`, `secondary`, `secondaryContainer`, `inkPrimary`, `inkSecondary`, `divider`, `success`/`successContainer`, `warning`/`warningContainer`, `danger`/`dangerContainer`. Tuned for WCAG AA contrast on both light and dark modes.
- **Component (`WpiosComponentTokens`)**: `screenHorizontalPadding = 16.dp`, `sectionGap = 12.dp`, `cardPadding = 16.dp`, `cardRadius = 16.dp`, `badgeRadius = 8.dp`, `minTouchTarget = 48.dp`, `iconInlineSize = 18.dp`.

Screens access tokens through `WpiosTokens.colors` and `WpiosTokens.components` (never raw hex values).

## 2. Component State Matrix

| Component | Default | Active / Selected | Disabled | Warning / Error |
|---|---|---|---|---|
| Primary Button | `accent` / `onAccent` | Pressed Material ripple | Muted surface / 38% ink | N/A |
| StatusBadge | `cardMuted` / `inkSecondary` | `accentContainer` / `onAccentContainer` | `cardMuted` / `inkSecondary` | `warningContainer`/`warning` or `dangerContainer`/`danger` |
| ErrorDetailsCard | `dangerContainer` / `danger` | Chip ripple -> LogViewer | N/A | Monospace `ErrorCodes` label |
| Master Switch Card | `accentContainer` / `onAccentContainer` | Switch `accent` thumb/track | Version mismatch / no root | Banner shown above card |
| Onboarding Root Gate | `warningContainer` badge (`Required`) | Spinner on `Request root access` | Cannot advance without `su` | `dangerContainer` + `ONBOARDING_ROOT_DENIED` |
