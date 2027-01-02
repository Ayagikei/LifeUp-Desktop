<p align="center">
 <img src="https://github.com/Ayagikei/LifeUp-Desktop/raw/master/imgs/desktop.png"/>
</p>
<h2 align="center" padding="100">LifeUp Desktop</h2>

<p align="center">Work with your Android tasks, rewards and journal on your computer over the local network.</p>

### Architecture

<p align="center">
 <img src="https://github.com/Ayagikei/LifeUp-Desktop/raw/master/imgs/cloud.png"/>
</p>

### Installation

<p align="center">

  <a href="https://github.com/Ayagikei/LifeUp-Desktop/releases">
    <img src="https://img.shields.io/static/v1?labelColor=56595b&color=a6c6ff&logo=github&logoColor=ffffff&label=Github%20Release&style=for-the-badge&message=get"/>
  </a>
</p>

<br/>

### Connect your phone

1. Open LifeUp and finish the welcome screens on your Android phone.
2. Open LifeUp Cloud, grant access to LifeUp and start its service.
3. Open **Settings** on the computer. Choose automatic discovery or enter the phone address and port shown in Cloud.
4. Alternatively, with LifeUp Cloud 4.0.0 or later, choose **Pair by QR code**. Scan the code in Cloud, check the computer address and tap **Allow once**. The code expires after two minutes.
5. Check the phone address. If Cloud requires an access token, enter it on the computer, then choose **Connect**.

Use a trusted local network. Traffic between Desktop and Cloud uses HTTP. Pairing shares the phone address and port and leaves the access token and permission settings on the phone unchanged.

### Features

- Plan tasks, edit subtasks and rewards, track counts, review history and reuse templates. Each attribute shown beside an XP amount receives the full amount.
- Find tasks by tag, attribute or reward item. Share a list as Markdown checkboxes or a PNG card, and open links in supported desktop apps.
- See your balance and highest-level attributes in the sidebar. Open Status to review your wallet and level progress. Set achievement conditions and claim earned rewards.
- Buy items in **Shop** (`Ctrl+4`) and use them in **Inventory** (`Ctrl+B`). On macOS, use Command instead of Ctrl. Each page keeps its own filters and scroll position as you switch between them.
- Craft recipes and configure item effects by choosing items and skills by name.
- With a phone and Cloud build advertising `item.profile_guard`, add **Desktop effects** to a voucher. For example, open Steam and start a 30-minute reminder after the phone confirms use. Effects stay on this computer and do not replace phone effects.
- Select **Settings → Language**, then restart Desktop. Follow the system or choose English, Simplified or Traditional Chinese, Japanese, Korean, Spanish, German, French, Italian, Portuguese, Turkish, Russian, Indonesian or Arabic.
- Write journal entries, attach pictures and export entries or favorites as Markdown. Type a tag and press Enter to add it. Select a tag to rename it. Tags are stored as readable hashtags in notes or journal text.
- Run a countdown or stopwatch on the computer, even offline. Sync completed focus records later, or control the phone timer when you want the phone to handle rewards.
- Review and export statistics, balances, experience, inventory changes, step counts and level rules. Save backups on the computer and send a backup to the phone for restoration.

### Working with different phone versions

Keep LifeUp Cloud running to read or change phone data. Local focus sessions can continue offline. Reconnect after upgrading either phone app so Desktop can check which actions are available.

- Reading item effects, task backgrounds and repeat settings requires LifeUp 1.109.6 and LifeUp Cloud 3.0.8 or later. Further controls depend on the features [reported by the connected phone and Cloud](https://docs.lifeupapp.fun/en/#/guide/api-reference?id=get-info).
- With compatible versions you can remove a repeat limit without changing the schedule, preview templates using the phone’s time zone, find unlisted items in Inventory, and change the task linked to a focus record without changing its reward. Older versions may require completing those edits on the phone.
- If a submission loses its reply, check the phone before creating another record. Retrying a saved desktop session reuses the same identifier on supported phones. Older versions compare times and duration.
- Review backup options before sharing a file. Older phone builds can include account information even when media is excluded. Use `.lfbak` to restore a backup. Compatible phones can also open older `.db` and `.zip` files. Keep Cloud in the foreground and confirm the restore on your phone.

### Build and run from source

Use a **full JDK 17** matching your CPU architecture (including `jpackage` for installers). The repository includes Gradle 8.13. The desktop app uses Kotlin 2.4.21, Compose Multiplatform 1.12.2 and Vico 3.3.1 for statistics charts. You do not need an Android SDK, a phone, a signing key or a separate Gradle installation for local development. The first build downloads dependencies from the Gradle plugin portal, Maven Central and Google Maven.

```sh
git clone https://github.com/Ayagikei/LifeUp-Desktop.git
cd LifeUp-Desktop
# Until 2.0 lands on master:
git switch feat/desktop-2
./gradlew --version
./gradlew :composeApp:verifyDesktop
./gradlew :composeApp:run
```

On Windows use `.\gradlew.bat` instead of `./gradlew`. In IntelliJ IDEA, open the repository root and select JDK 17 as the Gradle JVM. If the terminal and IDE disagree, compare the JVM in `./gradlew --version` with the IDE setting. On macOS you can run `export JAVA_HOME=$(/usr/libexec/java_home -v 17)`.

| Goal | Gradle task |
| --- | --- |
| Check logic and render Compose interactions with sample data | `:composeApp:verifyDesktop` |
| Compile the desktop JAR (not a standalone installer) | `:composeApp:desktopJar` |
| Run the checkout without installing it | `:composeApp:run` |
| Create a native installer on the current OS | `packageDistributionForCurrentOS` |

Once dependencies are cached, append `--offline`. Tests use local loopback servers and a graphics-capable desktop environment, not a paired phone. Running the app itself can reuse an existing installation’s preferences and reconnect to the last phone. Use a test profile for writes. Never attach access tokens, private journals or personal backups to issues.

**Packaging:** run `./gradlew packageDistributionForCurrentOS --stacktrace` on the target OS. Look under `composeApp/build/compose/binaries/main/` for `dmg/` (macOS), `msi/` (Windows, WiX 3) or `deb/` (Debian/Ubuntu, dpkg and fakeroot). Local packaging does not publish a release. A version tag or a manual release workflow is **not** a test build.

**Optional macOS install:** quit the installed app first. `./scripts/install-macos.sh` builds the package, checks its architecture, backs up the existing app under `~/Library/Application Support/`, then replaces and launches `/Applications/LifeUp Desktop.app`. It does not fetch sources or reset preferences. Use `:composeApp:run` if you do not want to replace an installed copy.

### Contributing and adapting the client

Start with a small change. For example, to add a new desktop effect, look at `ComputerAction.kt`, `ComputerEditor.kt` and `ComputerRuntime.kt` under `composeApp/src/desktopMain/kotlin/net/lifeupapp/app/ui/page/item/`. Keep the phone’s confirmation and the local action separate. The [LifeUp SDK](https://github.com/Ayagikei/LifeUp-SDK) documents the phone and Cloud APIs.

- **UI and behavior:** desktop code lives in `composeApp/src/desktopMain/kotlin/`. Reuse shared components and check light and dark themes.
- **Translations:** edit `composeApp/src/commonMain/composeResources/values*/`. English is the default; `values-zh` is Traditional Chinese and `values-zh-rCN` is Simplified Chinese. Preserve format arguments such as `%1$s`. Do not edit generated accessors.
- **Tests:** add focused checks under `composeApp/src/desktopTest/kotlin/` and register new groups in `DesktopChecks.kt`. Include the command and result, OS, JDK version and screenshots for visible changes in your PR.
- **Forks:** review package names, Windows upgrade UUID, preference keys, icons, update and download URLs before distributing a separate client. Check the rights to names, artwork, fonts and dependencies separately. Do not point a fork’s release automation at the official project.

See [AGENTS.md](AGENTS.md) for project conventions. Use a focused branch and English Conventional Commit messages, for example `fix(shop): 🐛 keep the selected quantity visible`.

### License

[MIT + NO CLAUDE (MITNC-1.0)](LICENSE) is a source-available license, not standard MIT. It excludes Anthropic and the other parties defined in Section 2(a). Under Section 2(c), independent users may choose their own tools for their own non-Anthropic purposes.

This license covers the project's own code. The [HONOR Sans font](composeApp/src/commonMain/composeResources/font/LICENSE.txt), icons and other separately licensed or rights-reserved materials retain their own terms.
