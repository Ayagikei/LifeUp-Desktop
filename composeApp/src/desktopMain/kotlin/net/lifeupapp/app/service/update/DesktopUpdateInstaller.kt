package net.lifeupapp.app.service.update

import net.lifeupapp.app.base.Val
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.zip.ZipFile

internal sealed interface SelfUpdateEligibility {
    data class Eligible(val installLocation: File) : SelfUpdateEligibility
    data class Ineligible(val reason: String) : SelfUpdateEligibility
}

internal object DesktopUpdateInstaller {

    fun currentAppPath(): String? {
        System.getProperty("jpackage.app-path")?.takeIf { it.isNotBlank() }?.let { return it }
        return runCatching { ProcessHandle.current().info().command().orElse(null) }.getOrNull()
    }

    fun resolveMacAppBundle(appPath: String?): File? {
        val raw = appPath?.takeIf { it.isNotBlank() } ?: return null
        var cursor: File? = File(raw).absoluteFile
        while (cursor != null) {
            if (cursor.name.endsWith(".app", ignoreCase = true) && cursor.isDirectory) {
                return cursor
            }
            cursor = cursor.parentFile
        }
        return null
    }

    fun canSelfUpdate(
        target: DesktopTarget,
        versionUnknown: Boolean = Val.AppVersion.isUnknown(),
        appPath: String? = currentAppPath(),
        writableCheck: (File) -> Boolean = { Files.isWritable(it.toPath()) },
    ): SelfUpdateEligibility {
        if (versionUnknown) return SelfUpdateEligibility.Ineligible("Development build without packaged version")
        if (!target.supportsSelfUpdate) return SelfUpdateEligibility.Ineligible("Platform requires manual installation")
        return when (target) {
            DesktopTarget.MACOS_ARM64, DesktopTarget.MACOS_X64 -> {
                val bundle = resolveMacAppBundle(appPath)
                    ?: return SelfUpdateEligibility.Ineligible("Not running inside a .app bundle")
                val normalized = bundle.absolutePath
                if (normalized.startsWith("/Volumes/")) {
                    return SelfUpdateEligibility.Ineligible("Running from a read-only mounted volume")
                }
                if (normalized.contains("/AppTranslocation/")) {
                    return SelfUpdateEligibility.Ineligible("Running under macOS App Translocation")
                }
                val parent = bundle.parentFile
                    ?: return SelfUpdateEligibility.Ineligible("Missing parent directory for app bundle")
                if (!parent.isDirectory || !writableCheck(parent)) {
                    return SelfUpdateEligibility.Ineligible("App bundle directory is not writable")
                }
                SelfUpdateEligibility.Eligible(bundle)
            }
            DesktopTarget.WINDOWS_X64 -> {
                val exe = appPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                    ?: return SelfUpdateEligibility.Ineligible("Unable to locate installed executable")
                SelfUpdateEligibility.Eligible(exe)
            }
            DesktopTarget.LINUX_X64, DesktopTarget.UNSUPPORTED ->
                SelfUpdateEligibility.Ineligible("Platform requires manual installation")
        }
    }

    /**
     * Extracts a single MSI entry from a trusted/verified ZIP archive with Zip Slip protection.
     */
    fun extractSingleMsiFromZip(zipFile: File, expectedName: String, destFile: File): Boolean {
        val parent = destFile.parentFile ?: return false
        parent.mkdirs()
        val destCanonical = destFile.canonicalFile
        if (destCanonical.parentFile != parent.canonicalFile) return false
        val temp = File(parent, "${destFile.name}.extracting")
        return try {
            ZipFile(zipFile).use { archive ->
                val entries = archive.entries().asSequence().toList()
                val entry = entries.singleOrNull() ?: return false
                if (entry.isDirectory) return false
                val entryName = entry.name.replace('\\', '/')
                if (entryName.contains('/') || entryName.contains("..") || entryName != expectedName) {
                    return false
                }
                archive.getInputStream(entry).use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
            }
            if (destFile.exists()) destFile.delete()
            if (!temp.renameTo(destFile)) {
                temp.copyTo(destFile, overwrite = true)
                temp.delete()
            }
            true
        } catch (_: IOException) {
            temp.delete()
            false
        } catch (_: IllegalArgumentException) {
            temp.delete()
            false
        }
    }

    fun defaultUpdatesDir(
        osName: String = System.getProperty("os.name").orEmpty(),
        userHome: String = System.getProperty("user.home").orEmpty(),
        localAppData: String? = System.getenv("LOCALAPPDATA"),
        xdgCacheHome: String? = System.getenv("XDG_CACHE_HOME"),
    ): File {
        val os = osName.lowercase(java.util.Locale.ROOT)
        return when {
            os.startsWith("mac") || os.startsWith("darwin") ->
                File(userHome, "Library/Caches/LifeUp Desktop/updates")
            os.startsWith("windows") ->
                File(localAppData?.takeIf { it.isNotBlank() } ?: File(userHome, "AppData/Local").path, "LifeUp Desktop/updates")
            else ->
                File(xdgCacheHome?.takeIf { it.isNotBlank() } ?: File(userHome, ".cache").path, "lifeup-desktop/updates")
        }
    }

    fun launchInstaller(
        stagedFile: File,
        target: DesktopTarget,
        installLocation: File,
        scriptDir: File,
        relaunch: Boolean,
        expectedVersion: String? = null,
        currentPid: Long = ProcessHandle.current().pid(),
    ): Boolean {
        if (!stagedFile.isFile) return false
        scriptDir.mkdirs()
        return when (target) {
            DesktopTarget.MACOS_ARM64, DesktopTarget.MACOS_X64 ->
                launchMacHelper(stagedFile, installLocation, scriptDir, relaunch, expectedVersion, currentPid)
            DesktopTarget.WINDOWS_X64 ->
                launchWindowsHelper(stagedFile, installLocation, scriptDir, relaunch, currentPid)
            else -> false
        }
    }

    private fun launchMacHelper(
        dmgFile: File,
        targetApp: File,
        scriptDir: File,
        relaunch: Boolean,
        expectedVersion: String?,
        currentPid: Long,
    ): Boolean {
        val scriptFile = File(scriptDir, "apply-update.sh")
        val logFile = File(scriptDir, "apply-update.log")
        // Positional args avoid shell injection for paths containing spaces or quotes.
        val script = """
            #!/bin/sh
            set -u
            OLD_PID="${'$'}1"
            DMG_PATH="${'$'}2"
            TARGET_APP="${'$'}3"
            RELAUNCH="${'$'}4"
            EXPECTED_VER="${'$'}5"
            APP_NAME="${'$'}(basename "${'$'}TARGET_APP")"
            PARENT_DIR="${'$'}(dirname "${'$'}TARGET_APP")"
            MNT=""
            STAGE=""
            BACKUP=""
            cleanup() {
              if [ -n "${'$'}MNT" ]; then
                hdiutil detach "${'$'}MNT" -force >/dev/null 2>&1 || true
                rmdir "${'$'}MNT" >/dev/null 2>&1 || true
              fi
              if [ -n "${'$'}STAGE" ]; then
                rm -rf "${'$'}STAGE" >/dev/null 2>&1 || true
              fi
            }
            restore_backup() {
              if [ -n "${'$'}BACKUP" ] && [ -e "${'$'}BACKUP/${'$'}APP_NAME" ]; then
                rm -rf "${'$'}TARGET_APP" >/dev/null 2>&1 || true
                mv "${'$'}BACKUP/${'$'}APP_NAME" "${'$'}TARGET_APP" >/dev/null 2>&1 || true
              fi
              if [ "${'$'}RELAUNCH" = "1" ]; then
                open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true
              fi
            }
            trap cleanup EXIT

            i=0
            while [ "${'$'}i" -lt 60 ]; do
              if ! kill -0 "${'$'}OLD_PID" 2>/dev/null; then
                break
              fi
              sleep 0.5
              i=${'$'}((i + 1))
            done

            MNT="${'$'}(mktemp -d "${'$'}{TMPDIR:-/tmp}/lifeup-dmg.XXXXXXXX")" || exit 1
            if ! hdiutil attach -nobrowse -readonly -mountpoint "${'$'}MNT" "${'$'}DMG_PATH"; then
              echo "hdiutil attach failed"
              if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
              exit 1
            fi

            SOURCE_APP="${'$'}MNT/${'$'}APP_NAME"
            if [ ! -d "${'$'}SOURCE_APP" ] || [ ! -f "${'$'}SOURCE_APP/Contents/Info.plist" ]; then
              echo "expected app bundle not found in DMG: ${'$'}APP_NAME"
              if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
              exit 1
            fi

            if [ -n "${'$'}EXPECTED_VER" ]; then
              NEW_VER="${'$'}(/usr/libexec/PlistBuddy -c "Print :CFBundleShortVersionString" "${'$'}SOURCE_APP/Contents/Info.plist" 2>/dev/null || true)"
              if [ "${'$'}NEW_VER" != "${'$'}EXPECTED_VER" ]; then
                echo "version mismatch: expected=${'$'}EXPECTED_VER actual=${'$'}NEW_VER"
                if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
                exit 1
              fi
            fi

            if [ -f "${'$'}TARGET_APP/Contents/Info.plist" ]; then
              OLD_ID="${'$'}(/usr/libexec/PlistBuddy -c "Print :CFBundleIdentifier" "${'$'}TARGET_APP/Contents/Info.plist" 2>/dev/null || true)"
              NEW_ID="${'$'}(/usr/libexec/PlistBuddy -c "Print :CFBundleIdentifier" "${'$'}SOURCE_APP/Contents/Info.plist" 2>/dev/null || true)"
              if [ -n "${'$'}OLD_ID" ] && [ -n "${'$'}NEW_ID" ] && [ "${'$'}OLD_ID" != "${'$'}NEW_ID" ]; then
                echo "bundle id mismatch: old=${'$'}OLD_ID new=${'$'}NEW_ID"
                if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
                exit 1
              fi
            fi

            # If the installed app is signed with an Apple Team ID, require the update to match and pass verification.
            OLD_TEAM="${'$'}(codesign -dvv "${'$'}TARGET_APP" 2>&1 | sed -n 's/^TeamIdentifier=//p' | head -n 1)"
            if [ -n "${'$'}OLD_TEAM" ] && [ "${'$'}OLD_TEAM" != "not set" ]; then
              NEW_TEAM="${'$'}(codesign -dvv "${'$'}SOURCE_APP" 2>&1 | sed -n 's/^TeamIdentifier=//p' | head -n 1)"
              if [ "${'$'}NEW_TEAM" != "${'$'}OLD_TEAM" ] || ! codesign --verify --deep --strict "${'$'}SOURCE_APP" >/dev/null 2>&1; then
                echo "signature/team mismatch: old=${'$'}OLD_TEAM new=${'$'}NEW_TEAM"
                if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
                exit 1
              fi
            fi

            STAGE="${'$'}(mktemp -d "${'$'}PARENT_DIR/.lifeup-update.XXXXXXXX")" || {
              echo "failed to create staging dir"
              if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
              exit 1
            }
            if ! ditto "${'$'}SOURCE_APP" "${'$'}STAGE/${'$'}APP_NAME"; then
              echo "ditto failed"
              if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
              exit 1
            fi

            if [ -e "${'$'}TARGET_APP" ]; then
              BACKUP_ROOT="${'$'}{HOME}/Library/Application Support"
              mkdir -p "${'$'}BACKUP_ROOT" >/dev/null 2>&1 || true
              BACKUP="${'$'}(mktemp -d "${'$'}BACKUP_ROOT/LifeUp-previous.XXXXXXXX")" || {
                echo "failed to create backup dir"
                if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
                exit 1
              }
              if ! mv "${'$'}TARGET_APP" "${'$'}BACKUP/${'$'}APP_NAME"; then
                echo "failed to backup existing app"
                rm -rf "${'$'}BACKUP" >/dev/null 2>&1 || true
                if [ "${'$'}RELAUNCH" = "1" ]; then open -n "${'$'}TARGET_APP" >/dev/null 2>&1 || true; fi
                exit 1
              fi
            fi

            if ! mv "${'$'}STAGE/${'$'}APP_NAME" "${'$'}TARGET_APP"; then
              echo "failed to swap app bundle, restoring backup"
              restore_backup
              exit 1
            fi

            if [ "${'$'}RELAUNCH" = "1" ]; then
              if ! open -n "${'$'}TARGET_APP"; then
                echo "relaunch failed, restoring backup"
                restore_backup
                exit 1
              fi
              sleep 3
              if ! pgrep -f "${'$'}TARGET_APP/Contents/MacOS/" >/dev/null 2>&1; then
                echo "new app exited immediately, restoring backup"
                restore_backup
                exit 1
              fi
              if [ -n "${'$'}BACKUP" ]; then
                rm -rf "${'$'}BACKUP" >/dev/null 2>&1 || true
              fi
            else
              echo "update applied; backup kept at ${'$'}BACKUP"
            fi

            rm -f "${'$'}DMG_PATH" >/dev/null 2>&1 || true
        """.trimIndent() + "\n"
        return try {
            scriptFile.writeText(script)
            scriptFile.setExecutable(true)
            ProcessBuilder(
                "/usr/bin/nohup", "/bin/sh", scriptFile.absolutePath,
                currentPid.toString(),
                dmgFile.absolutePath,
                targetApp.absolutePath,
                if (relaunch) "1" else "0",
                expectedVersion.orEmpty()
            ).redirectOutput(ProcessBuilder.Redirect.to(logFile))
                .redirectError(ProcessBuilder.Redirect.appendTo(logFile))
                .redirectInput(File("/dev/null"))
                .start()
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun launchWindowsHelper(
        msiFile: File,
        exeFile: File,
        scriptDir: File,
        relaunch: Boolean,
        currentPid: Long,
    ): Boolean {
        val scriptFile = File(scriptDir, "apply-update.ps1")
        val logFile = File(scriptDir, "apply-update.log")
        val script = """
            param(
              [int]${'$'}OldPid,
              [string]${'$'}MsiPath,
              [string]${'$'}ExePath,
              [int]${'$'}Relaunch
            )
            ${'$'}ErrorActionPreference = 'Continue'
            for (${'$'}i = 0; ${'$'}i -lt 60; ${'$'}i++) {
              if (-not (Get-Process -Id ${'$'}OldPid -ErrorAction SilentlyContinue)) { break }
              Start-Sleep -Milliseconds 500
            }
            ${'$'}proc = Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', "`"${'$'}MsiPath`"", '/qn', '/norestart') -Wait -PassThru
            if (${'$'}proc.ExitCode -ne 0) {
              Start-Process -FilePath 'msiexec.exe' -ArgumentList @('/i', "`"${'$'}MsiPath`"") | Out-Null
              exit ${'$'}proc.ExitCode
            }
            Remove-Item -LiteralPath ${'$'}MsiPath -Force -ErrorAction SilentlyContinue
            if (${'$'}Relaunch -eq 1 -and (Test-Path -LiteralPath ${'$'}ExePath)) {
              Start-Process -FilePath ${'$'}ExePath | Out-Null
            }
        """.trimIndent() + "\n"
        return try {
            scriptFile.writeText(script)
            ProcessBuilder(
                "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
                "-File", scriptFile.absolutePath,
                "-OldPid", currentPid.toString(),
                "-MsiPath", msiFile.absolutePath,
                "-ExePath", exeFile.absolutePath,
                "-Relaunch", if (relaunch) "1" else "0"
            ).redirectOutput(ProcessBuilder.Redirect.to(logFile))
                .redirectError(ProcessBuilder.Redirect.appendTo(logFile))
                .start()
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
