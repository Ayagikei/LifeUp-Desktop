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
- Write journal entries, attach pictures and export entries or favorites as Markdown. Type a tag and press Enter to add it. Select a tag to rename it. Tags are stored as readable hashtags in notes or journal text.
- Run a countdown or stopwatch on the computer, even offline. Sync completed focus records later, or control the phone timer when you want the phone to handle rewards.
- Review and export statistics, balances, experience, inventory changes, step counts and level rules. Save backups on the computer and send a backup to the phone for restoration.

### Working with different phone versions

Keep LifeUp Cloud running to read or change phone data. Local focus sessions can continue offline. Reconnect after upgrading either phone app so Desktop can check which actions are available.

- Reading item effects, task backgrounds and repeat settings requires LifeUp 1.109.6 and LifeUp Cloud 3.0.8 or later. Further controls depend on the features [reported by the connected phone and Cloud](https://docs.lifeupapp.fun/en/#/guide/api-reference?id=get-info).
- With compatible versions you can remove a repeat limit without changing the schedule, preview templates using the phone’s time zone, find unlisted items in Inventory, and change the task linked to a focus record without changing its reward. Older versions may require completing those edits on the phone.
- If a submission loses its reply, check the phone before creating another record. Retrying a saved desktop session reuses the same identifier on supported phones. Older versions compare times and duration.
- Review backup options before sharing a file. Older phone builds can include account information even when media is excluded. Use `.lfbak` to restore a backup. Compatible phones can also open older `.db` and `.zip` files. Keep Cloud in the foreground and confirm the restore on your phone.

### Run from source

```sh
./gradlew :composeApp:run
```

Run the offline contract and Compose interaction checks after dependencies are installed.

```sh
./gradlew --offline -I scripts/verify-desktop.gradle :composeApp:verifyDesktop
```

If you need to develop more functions linked with LifeUp, please also check
the [LifeUp SDK](https://github.com/Ayagikei/LifeUp-SDK).

### Contribution

We're glad to review your pull requests. Feel free to improve this project.

Please follow our commit message standard. Other than that, there are no special requirements.
