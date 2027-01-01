# AGENTS.md

> Use English for agent-facing notes and commit messages in this repository.

## Repository Overview

LifeUp Desktop is a Compose Desktop LAN client for LifeUp Cloud. It is **not** `LifeUp-SDK/desktop/` (that folder is only a pointer).

Talks to Cloud over HTTP:

- REST GET for lists (`/tasks`, `/items`, `/skills`, `/coin`, …)
- `GET /api/contentprovider?url=lifeup://api/{method}` for mutations via `ApiServiceImpl.callApi()`

Do not invent a second HTTP stack.

## Design system

Use the design tokens in `composeApp/src/desktopMain/kotlin/net/lifeupapp/app/ui/theme/`. Paths below are relative to `net/lifeupapp/app/`.

Two styles, both follow system dark:

| Style | Surfaces | Default accent |
| --- | --- | --- |
| Journal | cream desk / paper cards | copper `#C45C26` |
| Modern | white / zinc desktop | blue `#2563EB` |

User may override accent (`themeStyle`, `accentArgb` prefs; `0` = style default). HONOR Sans only.

**Do not** reintroduce old teal `#006A65`, Material `NavigationRail`, or full-width colored AppBars.

### Shared UI (use these, do not copy styles)

| Piece | Path |
| --- | --- |
| Tokens | `ui/theme/Color.kt`, `Dimens.kt`, `Theme.kt` |
| Sidebar | `ui/shell/AppSidebar.kt` |
| Page chrome | `ui/component/PageScaffold.kt`, `PageHeader.kt` |
| Lists / cards | `ui/component/AppList.kt`, `AppCard.kt` |
| Chips / coin | `ui/component/MetaChip.kt`, `CoinAmount.kt` |
| Scroll fade | `ui/component/ScrollChrome.kt` (`ScrollEdgeFade`) |
| Category title | `ui/component/CategoryMenuTitle.kt` |

New screens: `PageScaffold` + `AppList` + `AppCard`. Hardcoded hex in pages is a bug — go through `MaterialTheme.colors` / `LocalAppPalette` / `AppDimens`.

To change look later, edit tokens + these components. Do not restyle each page.

## API contract

- Auth header is the raw token, not `Bearer`
- Mutations go through `/api/contentprovider`, not `/api` start-activity
- Desktop `Task` may lag SDK: do not merge `countProgress` and `repeatEndCondition`
- Wiki can lag; Cloud `KtorService.kt` + LifeUp scheme handlers are the contract
- Keep `@Serializable` on transport models

## Working rules

- Keep diffs small. Prefer the existing `ApiService` path.
- Phone-only APIs (`goto`, `toast`, `confirm_dialog`, …) stay out of Desktop.
- Do not add a theme store. Two styles + one accent is enough.
- Keep phone Pomodoro (`pomodoro_timer` + `/pomodoro_records`), local focus and item countdowns separate. Only the phone settles its timer rewards. Item reminders must not award focus credit.
- Missing LifeUp APIs that Desktop cannot fake: `LifeUp/docs/kb/desktop-cloud-api-gaps.md`. Task lists archive via `status=1` (no `include_hidden`). Shop/synthesis use `include_hidden`. Achievements have no hidden field. Phone-only: `goto` / `toast` / `app_settings`.
## Local development and verification

- Use the checked-in wrapper and a host-native JDK 17. No Android SDK, signing secrets, service accounts or personal data are required. Use `.\gradlew.bat` on Windows.
- From the root, run `./gradlew --version`, then `./gradlew :composeApp:verifyDesktop :composeApp:desktopJar`. Use `--offline` only with a primed dependency cache. The verification task is defined in `composeApp/build.gradle.kts`; the old init script is no longer required.
- `./gradlew :composeApp:run` launches the checkout and may reconnect to a saved phone. Never test writes or automation against a personal phone without explicit approval.
- The test entry point is `composeApp/src/desktopTest/kotlin/DesktopChecks.kt`. Exercise the real implementation; use fixtures or loopback services for I/O. For visual checks set `LIFEUP_DESKTOP_SCREENSHOTS` to an existing absolute output directory and `LIFEUP_DESKTOP_TEST_LOCALE` to a supported language tag (e.g. `en` or `zh-CN`). Use only sample content.
- Keep all 14 locale resources in sync under `composeApp/src/commonMain/composeResources/`. Default is English; `values-zh` is Traditional, `values-zh-rCN` is Simplified. Keep format placeholders, escaped line breaks and product names intact.
- A local installer uses `./gradlew packageDistributionForCurrentOS --stacktrace`. Check `composeApp/build/compose/binaries/main/`. Build on the target OS and architecture. Do not run `scripts/install-macos.sh`, push tags or dispatch releases for ordinary verification.
- Do not commit local IDE state, generated output, credentials, screenshots of private data or planning notes. Do not mix release infrastructure changes into a feature PR.

## Commit style

Conventional Commits, English subject, emoji after scope (same as LifeUp-SDK).
