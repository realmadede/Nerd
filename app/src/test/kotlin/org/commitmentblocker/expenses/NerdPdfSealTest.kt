package org.commitmentblocker.expenses

import org.commitmentblocker.security.IntegritySigner
import org.junit.Assert.assertEquals
import org.junit.Test

class NerdPdfSealTest {

    private class FakeSigner(private val secret: String) : IntegritySigner {
        override fun sign(payload: String): String =
            NerdPdfExporter.sha256Hex("$secret|$payload".toByteArray(Charsets.UTF_8))

        override fun verify(payload: String, signature: String): Boolean =
            sign(payload) == signature
    }

    @Test
    fun authenticPdfVerifiesOnSameDevice() {
        val signer = FakeSigner("device-key-A")
        val rawPdf = "%PDF-1.4\n1 0 obj\n(Nerd Statement)\nendobj\n%%EOF\n".toByteArray(Charsets.UTF_8)
        val dataHash = NerdPdfExporter.sha256Hex("sample-data".toByteArray(Charsets.UTF_8))

        val sealed = NerdPdfExporter.appendVerificationSeal(
            rawPdfBytes = rawPdf,
            statementId = "NRD-202612-ABCDEF12",
            monthIso = "2026-12",
            currencyCode = "TZS",
            profileName = "Bagomwa Raphael",
            dataSha256 = dataHash,
            generatedAtIso = "2026-12-20T12:00:00Z",
            appVersion = "2.6.0",
            signer = signer
        )

        val result = NerdPdfExporter.verifyPdfBytes(sealed, signer)
        assertEquals(PdfVerificationStatus.VERIFIED_THIS_DEVICE, result.status)
        assertEquals("NRD-202612-ABCDEF12", result.statementId)
        assertEquals("Bagomwa Raphael", result.profileName)
    }

    @Test
    fun tamperedPdfIsDetectedImmediately() {
        val signer = FakeSigner("device-key-A")
        val rawPdf = "%PDF-1.4\n1 0 obj\n(TSh 50,000)\nendobj\n%%EOF\n".toByteArray(Charsets.UTF_8)
        val dataHash = NerdPdfExporter.sha256Hex("sample-data".toByteArray(Charsets.UTF_8))

        val sealed = NerdPdfExporter.appendVerificationSeal(
            rawPdfBytes = rawPdf,
            statementId = "NRD-202612-ABCDEF12",
            monthIso = "2026-12",
            currencyCode = "TZS",
            profileName = "Bagomwa Raphael",
            dataSha256 = dataHash,
            generatedAtIso = "2026-12-20T12:00:00Z",
            appVersion = "2.6.0",
            signer = signer
        )

        // Tamper with 1 byte in the PDF body (e.g. changing "50,000" to "90,000")
        val tampered = sealed.copyOf()
        val idx = String(tampered, Charsets.UTF_8).indexOf("50,000")
        tampered[idx] = '9'.code.toByte()

        val result = NerdPdfExporter.verifyPdfBytes(tampered, signer)
        assertEquals(PdfVerificationStatus.TAMPERED, result.status)
    }

    @Test
    fun pdfFromAnotherDeviceReportsIntegrityValidExternalDevice() {
        val deviceASigner = FakeSigner("device-key-A")
        val deviceBSigner = FakeSigner("device-key-B")
        val rawPdf = "%PDF-1.4\n1 0 obj\n(Nerd Statement)\nendobj\n%%EOF\n".toByteArray(Charsets.UTF_8)
        val dataHash = NerdPdfExporter.sha256Hex("sample-data".toByteArray(Charsets.UTF_8))

        val sealed = NerdPdfExporter.appendVerificationSeal(
            rawPdfBytes = rawPdf,
            statementId = "NRD-202612-ABCDEF12",
            monthIso = "2026-12",
            currencyCode = "TZS",
            profileName = "Bagomwa Raphael",
            dataSha256 = dataHash,
            generatedAtIso = "2026-12-20T12:00:00Z",
            appVersion = "2.6.0",
            signer = deviceASigner
        )

        val result = NerdPdfExporter.verifyPdfBytes(sealed, deviceBSigner)
        assertEquals(PdfVerificationStatus.VERIFIED_INTEGRITY_OTHER_DEVICE, result.status)
    }

    @Test
    fun unsealedPdfReportsUnverified() {
        val signer = FakeSigner("device-key-A")
        val normalPdf = "%PDF-1.4\n1 0 obj\n(Fake Statement)\nendobj\n%%EOF\n".toByteArray(Charsets.UTF_8)
        val result = NerdPdfExporter.verifyPdfBytes(normalPdf, signer)
        assertEquals(PdfVerificationStatus.UNVERIFIED_NO_SEAL, result.status)
    }

    @Test
    fun profileNameWithBackslashAndQuotesRoundTripsCleanly() {
        val signer = FakeSigner("device-key-A")
        val rawPdf = "%PDF-1.4\n1 0 obj\n(Nerd)\nendobj\n%%EOF\n".toByteArray(Charsets.UTF_8)
        val dataHash = NerdPdfExporter.sha256Hex("sample".toByteArray(Charsets.UTF_8))
        val trickyProfile = "A\\n\"B\"\\C"

        val sealed = NerdPdfExporter.appendVerificationSeal(
            rawPdfBytes = rawPdf,
            statementId = "NRD-202612-11223344",
            monthIso = "2026-12",
            currencyCode = "USD",
            profileName = trickyProfile,
            dataSha256 = dataHash,
            generatedAtIso = "2026-12-27T10:00:00Z",
            appVersion = "4.8.2",
            signer = signer
        )

        val result = NerdPdfExporter.verifyPdfBytes(sealed, signer)
        assertEquals(PdfVerificationStatus.VERIFIED_THIS_DEVICE, result.status)
        assertEquals(trickyProfile, result.profileName)
    }
}
