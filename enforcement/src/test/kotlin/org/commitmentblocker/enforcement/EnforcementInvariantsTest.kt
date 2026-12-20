package org.commitmentblocker.enforcement

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FakePackagePolicyController(
    private val deviceOwner: Boolean = true
) : PackagePolicyController {
    val suspendedPackages = mutableSetOf<String>()
    val uninstallBlockedPackages = mutableSetOf<String>()
    var selfUninstallBlocked: Boolean = false

    override fun isDeviceOwner(): Boolean = deviceOwner

    override fun setSelfUninstallBlocked(blocked: Boolean): PolicyActionResult {
        if (!deviceOwner) return PolicyActionResult(false, false, "Not Device Owner")
        selfUninstallBlocked = blocked
        return PolicyActionResult(true, true, "OK")
    }

    override fun setPackageUninstallBlocked(packageName: String, blocked: Boolean): PolicyActionResult {
        if (!deviceOwner) return PolicyActionResult(false, false, "Not Device Owner")
        if (blocked) uninstallBlockedPackages += packageName else uninstallBlockedPackages -= packageName
        return PolicyActionResult(true, true, "OK")
    }

    override fun suspendPackage(packageName: String): PolicyActionResult {
        if (!deviceOwner) return PolicyActionResult(false, false, "Not Device Owner")
        suspendedPackages += packageName
        return PolicyActionResult(true, true, "Suspended $packageName")
    }

    override fun unsuspendPackage(packageName: String): PolicyActionResult {
        if (!deviceOwner) return PolicyActionResult(false, false, "Not Device Owner")
        suspendedPackages -= packageName
        return PolicyActionResult(true, true, "Unsuspended $packageName")
    }

    override fun isPackageSuspended(packageName: String): Boolean = packageName in suspendedPackages

    override fun applyBrowserUrlBlocklist(domains: List<String>): PolicyActionResult =
        PolicyActionResult(deviceOwner, deviceOwner, "Fake blocklist")

    override fun clearBrowserUrlBlocklist(): PolicyActionResult =
        PolicyActionResult(deviceOwner, deviceOwner, "Fake clear")

    override fun setGrayscaleEnabled(enabled: Boolean): PolicyActionResult =
        PolicyActionResult(deviceOwner, deviceOwner, "Fake grayscale")
}

class EnforcementInvariantsTest {

    @Test
    fun `controller refuses enforcement and never reports verified success when not Device Owner`() {
        val nonOwner = FakePackagePolicyController(deviceOwner = false)
        val suspendResult = nonOwner.suspendPackage("com.example.app")
        val blockResult = nonOwner.setSelfUninstallBlocked(true)

        assertFalse(suspendResult.succeeded)
        assertFalse(suspendResult.verifiedBySystem)
        assertFalse(blockResult.succeeded)
        assertFalse(blockResult.verifiedBySystem)
    }

    @Test
    fun `suspending one package leaves other packages unaffected`() {
        val controller = FakePackagePolicyController(deviceOwner = true)
        controller.suspendPackage("com.example.a")

        assertTrue(controller.isPackageSuspended("com.example.a"))
        assertFalse(controller.isPackageSuspended("com.example.b"))
    }
}
