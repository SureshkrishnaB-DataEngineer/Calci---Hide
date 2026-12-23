package io.github.sureshkrishnab.vaultshield.apphide

import java.io.BufferedReader
import java.io.InputStreamReader
import kotlin.system.exitProcess

/**
 * Privileged Shizuku UserService executing inside Shizuku's shell (UID 2000) process.
 * Uses strict argument arrays (never shell string interpolation) and validates every
 * package name against [AppHideDecisionEngine.isValidPackageName].
 */
class ShizukuAppHideUserService : IAppHideService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun setAppHidden(packageName: String?, hidden: Boolean): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!AppHideDecisionEngine.isValidPackageName(pkg)) return false
        val action = if (hidden) "disable-user" else "enable"
        return runCatching {
            val process = ProcessBuilder("pm", action, "--user", "0", pkg)
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().use(BufferedReader::readText)
            process.waitFor() == 0
        }.getOrDefault(false)
    }

    override fun isAppHidden(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (!AppHideDecisionEngine.isValidPackageName(pkg)) return false
        return getDisabledUserPackages().contains(pkg)
    }

    override fun getDisabledUserPackages(): Array<String> {
        return runCatching {
            val process = ProcessBuilder("pm", "list", "packages", "-d", "--user", "0")
                .redirectErrorStream(true)
                .start()
            val lines = BufferedReader(InputStreamReader(process.inputStream)).use { reader ->
                reader.readLines()
            }
            process.waitFor()
            lines
                .mapNotNull { line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("package:")) {
                        trimmed.removePrefix("package:").trim().takeIf { it.isNotEmpty() }
                    } else null
                }
                .toTypedArray()
        }.getOrDefault(emptyArray())
    }
}
