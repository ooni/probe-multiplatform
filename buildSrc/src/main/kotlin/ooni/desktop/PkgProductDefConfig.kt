package ooni.desktop

import org.gradle.api.Project
import java.io.File

/**
 * Passes `--resource-dir` to `packagePkg` / `packageReleasePkg` so jpackage uses our
 * `product-def.plist` instead of OpenJDK's hardcoded `10.11` default (fixes ITMS-90264).
 * Keep [resourceDir] dedicated to PKG overrides so jpackage doesn't pick up unrelated plists.
 */
fun Project.configurePkgProductDef(resourceDir: File) {
    PKG_PACKAGE_TASK_NAMES.forEach { taskName ->
        tasks.matching { it.name == taskName }.configureEach {
            logger.lifecycle("$name: setting jpackage PKG resource dir → ${resourceDir.absolutePath}")
            inputs.dir(resourceDir)
            freeArgsOf(this).addAll("--resource-dir", resourceDir.absolutePath)
        }
    }
}

private val PKG_PACKAGE_TASK_NAMES = setOf("packagePkg", "packageReleasePkg")
