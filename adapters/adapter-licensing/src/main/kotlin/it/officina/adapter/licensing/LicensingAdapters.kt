package it.officina.adapter.licensing

import it.officina.kernel.api.licensing.LicenseVerificationResult
import it.officina.kernel.api.licensing.OnlineActivationResponse
import it.officina.kernel.api.licensing.SignedLicensePayload
import it.officina.kernel.api.ports.output.ClockPort
import it.officina.kernel.api.ports.output.HardwareFingerprintPort
import it.officina.kernel.api.ports.output.LicenseGatewayPort
import it.officina.kernel.api.ports.output.LicenseVerifierPort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64

/**
 * Production Offline Ed25519 License Verifier using JDK 17 JCA (`Ed25519`).
 *
 * Security invariants (AGENTS.md §2.4):
 * - Zero production private signing keys are ever stored in the repository.
 * - Verifies `OFFLIC1.<base64UrlPayload>.<base64UrlSignature>` tokens strictly against
 *   the configured X.509 SPKI Ed25519 Public Key.
 */
class Ed25519LicenseVerifierAdapter(
    publicKeyX509Base64: String = resolveConfiguredPublicKey(),
) : LicenseVerifierPort {

    companion object {
        const val TOKEN_PREFIX = "OFFLIC1"

        // Public-only X.509 SPKI Ed25519 verification key (override via -Dofficina.license.publicKey or OFFICINA_LICENSE_PUBLIC_KEY)
        const val DEFAULT_PUBLIC_KEY_X509_B64 =
            "MCowBQYDK2VwAyEAyBTNcJKqOzvO77a7OEoap1tpnebOAzPZ+MdZo0m5j/0="

        fun resolveConfiguredPublicKey(): String =
            System.getProperty("officina.license.publicKey")?.trim()?.takeIf { it.isNotEmpty() }
                ?: System.getenv("OFFICINA_LICENSE_PUBLIC_KEY")?.trim()?.takeIf { it.isNotEmpty() }
                ?: DEFAULT_PUBLIC_KEY_X509_B64
    }

    private val keyFormat = Regex("^PART-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}$")
    private val json = Json { ignoreUnknownKeys = true }
    private val publicKey: PublicKey = KeyFactory.getInstance("Ed25519")
        .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyX509Base64.trim())))

    override fun verifyProductKey(productKey: String): Boolean =
        keyFormat.matches(productKey.trim().uppercase())

    override fun verifySignedCertificate(
        certificateToken: String,
        expectedRequestCode: String?,
    ): LicenseVerificationResult {
        val compactToken = extractCompactToken(certificateToken)
        if (compactToken.isEmpty()) {
            return LicenseVerificationResult(
                valid = false,
                errorMessage = "Certificato vuoto o formato .lic non riconosciuto (atteso prefisso $TOKEN_PREFIX.).",
            )
        }

        val parts = compactToken.split('.')
        if (parts.size != 3 || parts[0] != TOKEN_PREFIX) {
            return LicenseVerificationResult(
                valid = false,
                errorMessage = "Struttura certificato .lic non valida: atteso formato $TOKEN_PREFIX.<payload>.<firma>.",
            )
        }

        val payloadB64 = parts[1]
        val signatureB64 = parts[2]

        val sigBytes = runCatching { Base64.getUrlDecoder().decode(signatureB64) }.getOrElse {
            return LicenseVerificationResult(valid = false, errorMessage = "Firma Base64URL corrotta nel file .lic.")
        }

        val signatureValid = runCatching {
            val verifier = Signature.getInstance("Ed25519")
            verifier.initVerify(publicKey)
            verifier.update(payloadB64.toByteArray(Charsets.US_ASCII))
            verifier.verify(sigBytes)
        }.getOrDefault(false)

        if (!signatureValid) {
            return LicenseVerificationResult(
                valid = false,
                errorMessage = "Firma crittografica Ed25519 NON valida o certificato manomesso.",
            )
        }

        val payload = runCatching {
            val payloadJson = String(Base64.getUrlDecoder().decode(payloadB64), Charsets.UTF_8)
            json.decodeFromString(SignedLicensePayload.serializer(), payloadJson)
        }.getOrElse { err ->
            return LicenseVerificationResult(
                valid = false,
                errorMessage = "Impossibile decodificare gli entitlement dal certificato: ${err.message}",
            )
        }

        val bound = payload.boundRequestCode?.trim()?.uppercase().orEmpty()
        val expected = expectedRequestCode?.trim()?.uppercase().orEmpty()
        if (bound.isNotEmpty() && expected.isNotEmpty()) {
            val matchesFullOrShort = expected == bound || expected.startsWith(bound) || bound.startsWith(expected)
            if (!matchesFullOrShort) {
                return LicenseVerificationResult(
                    valid = false,
                    errorMessage = "Certificato emesso per un altro PC (atteso $bound, rilevato $expected).",
                )
            }
        }

        return LicenseVerificationResult(valid = true, payload = payload)
    }

    private fun extractCompactToken(raw: String): String =
        raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .joinToString("")
}

/**
 * Offline Ed25519 Certificate Generator utility for vendor provisioning & automated tests.
 * Uses an external PKCS#8 private key provided by the caller (never embedded in production client).
 */
object Ed25519LicenseSigner {
    private val json = Json { encodeDefaults = true }

    data class GeneratedKeyPairBase64(
        val publicKeyX509Base64: String,
        val privateKeyPkcs8Base64: String,
    )

    fun generateKeyPairBase64(): GeneratedKeyPairBase64 {
        val kp = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
        return GeneratedKeyPairBase64(
            publicKeyX509Base64 = Base64.getEncoder().encodeToString(kp.public.encoded),
            privateKeyPkcs8Base64 = Base64.getEncoder().encodeToString(kp.private.encoded),
        )
    }

    fun signCertificate(
        payload: SignedLicensePayload,
        privateKeyPkcs8Base64: String,
        includeHeaderComments: Boolean = true,
    ): String {
        val privateKey = KeyFactory.getInstance("Ed25519")
            .generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(privateKeyPkcs8Base64.trim())))
        val payloadJson = json.encodeToString(SignedLicensePayload.serializer(), payload)
        val payloadB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.toByteArray(Charsets.UTF_8))

        val signer = Signature.getInstance("Ed25519")
        signer.initSign(privateKey)
        signer.update(payloadB64.toByteArray(Charsets.US_ASCII))
        val sigB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign())

        val token = "${Ed25519LicenseVerifierAdapter.TOKEN_PREFIX}.$payloadB64.$sigB64"
        return if (!includeHeaderComments) {
            token
        } else {
            buildString {
                appendLine("# Officina CNC Platform — Certificato Licenza Ed25519 (.lic)")
                appendLine("# Piano: ${payload.planName} | Max CNC: ${payload.maxMachines} | Scadenza: ${payload.expiresAtLabel}")
                if (!payload.boundRequestCode.isNullOrBlank()) {
                    appendLine("# Vincolato a Request Code: ${payload.boundRequestCode}")
                }
                appendLine(token)
            }
        }
    }
}

/**
 * Deterministic OS / Hardware Fingerprint adapter generating `REQ-XXXX-XXXX` and `REQ-XXXX-XXXX-XXXX-XXXX`.
 */
class OsHardwareFingerprintAdapter : HardwareFingerprintPort {

    private val cachedFullCode: String by lazy { computeFullCode() }

    override fun shortRequestCode(): String =
        cachedFullCode.split('-').take(3).joinToString("-")

    override fun fullRequestCode(): String = cachedFullCode

    private fun computeFullCode(): String {
        val host = runCatching { InetAddress.getLocalHost().hostName }.getOrDefault("ws")
        val macHex = runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                .asSequence()
                .filter { !it.isLoopback && !it.isVirtual && it.hardwareAddress != null }
                .mapNotNull { it.hardwareAddress }
                .filter { it.size >= 6 }
                .map { bytes -> bytes.joinToString("") { b -> "%02x".format(b) } }
                .sorted()
                .firstOrNull()
        }.getOrNull().orEmpty()

        val rawIdentity = buildString {
            append(System.getProperty("os.name").orEmpty())
            append('|')
            append(System.getProperty("os.arch").orEmpty())
            append('|')
            append(host.lowercase())
            append('|')
            append(macHex.ifEmpty { System.getProperty("user.name").orEmpty() })
        }

        val digestHex = MessageDigest.getInstance("SHA-256")
            .digest(rawIdentity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02X".format(it) }

        val g1 = digestHex.substring(0, 4)
        val g2 = digestHex.substring(4, 8)
        val g3 = digestHex.substring(8, 12)
        val g4 = digestHex.substring(12, 16)
        return "REQ-$g1-$g2-$g3-$g4"
    }
}

/**
 * Asynchronous HTTP Activation Gateway using standard JDK 17 `HttpClient`.
 * In Phase 1 standalone mode, contacts the configured e-commerce activation endpoint if online;
 * in Phase 2, this exact adapter moves inside `workshop-server`.
 */
class HttpLicenseGatewayAdapter(
    private val gatewayEndpointUrl: String = resolveGatewayUrl(),
) : LicenseGatewayPort {

    companion object {
        fun resolveGatewayUrl(): String =
            System.getProperty("officina.license.gatewayUrl")?.trim().orEmpty()
                .ifEmpty { System.getenv("OFFICINA_LICENSE_GATEWAY_URL")?.trim().orEmpty() }
    }

    private val json = Json { ignoreUnknownKeys = true }
    private val client: HttpClient by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(4))
            .build()
    }

    override suspend fun requestSignedCertificate(
        productKey: String,
        fullRequestCode: String,
    ): OnlineActivationResponse = withContext(Dispatchers.IO) {
        if (gatewayEndpointUrl.isBlank()) {
            return@withContext OnlineActivationResponse(
                reachable = false,
                signedCertificateToken = null,
                diagnosticMessage = "Portale e-commerce non configurato o postazione offline: importa il file .lic firmato Ed25519 nella scheda 'Attivazione Offline (.lic)'.",
            )
        }

        runCatching {
            val bodyJson = """{"productKey":"${productKey.trim()}","requestCode":"${fullRequestCode.trim()}"}"""
            val req = HttpRequest.newBuilder()
                .uri(URI.create(gatewayEndpointUrl))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(bodyJson, Charsets.UTF_8))
                .build()

            val resp = client.send(req, HttpResponse.BodyHandlers.ofString(Charsets.UTF_8))
            if (resp.statusCode() !in 200..299) {
                return@withContext OnlineActivationResponse(
                    reachable = true,
                    signedCertificateToken = null,
                    diagnosticMessage = "Attivazione rifiutata dal server licenze (HTTP ${resp.statusCode()}).",
                )
            }

            val rawBody = resp.body().trim()
            val token = if (rawBody.startsWith(Ed25519LicenseVerifierAdapter.TOKEN_PREFIX)) {
                rawBody
            } else {
                val obj = json.parseToJsonElement(rawBody).jsonObject
                obj["certificate"]?.jsonPrimitive?.content ?: rawBody
            }
            OnlineActivationResponse(
                reachable = true,
                signedCertificateToken = token,
                diagnosticMessage = "Certificato Ed25519 ricevuto dal gateway e-commerce.",
            )
        }.getOrElse { err ->
            OnlineActivationResponse(
                reachable = false,
                signedCertificateToken = null,
                diagnosticMessage = "Impossibile contattare il server e-commerce (${err.message}). Puoi attivare subito offline caricando il file .lic.",
            )
        }
    }
}

class SystemClockAdapter : ClockPort {
    private val dateFormatter = DateTimeFormatter.ofPattern("dd/MM").withZone(ZoneId.systemDefault())
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault())

    override fun nowEpochMillis(): Long = System.currentTimeMillis()
    override fun formatDate(epochMs: Long): String = dateFormatter.format(Instant.ofEpochMilli(epochMs))
    override fun formatDateTime(epochMs: Long): String = dateTimeFormatter.format(Instant.ofEpochMilli(epochMs))
}

/**
 * Vendor CLI entry point (`./gradlew :adapters:adapter-licensing:licenseCli --args="..."`)
 * for generating an offline Ed25519 keypair outside the repo and signing customer `.lic` files.
 */
object LicenseSignerCli {
    @JvmStatic
    fun main(args: Array<String>) {
        val cmd = args.firstOrNull()?.lowercase() ?: "help"
        val opts = parseArgs(args.drop(1))
        val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(ZoneId.systemDefault())

        when (cmd) {
            "keygen" -> {
                val outDir = File(opts["--out"] ?: File(System.getProperty("user.home"), ".officina-vendor-keys").absolutePath)
                outDir.mkdirs()
                val kp = Ed25519LicenseSigner.generateKeyPairBase64()
                val pubFile = File(outDir, "ed25519_public_x509.txt").apply { writeText(kp.publicKeyX509Base64) }
                val privFile = File(outDir, "ed25519_private_pkcs8.key").apply { writeText(kp.privateKeyPkcs8Base64) }
                println("Chiavi Ed25519 generate con successo (NON committare la chiave privata in Git!):")
                println("  Public Key (X.509 B64): ${kp.publicKeyX509Base64}")
                println("  Salvata in: ${pubFile.absolutePath}")
                println("  Private Key salvata in: ${privFile.absolutePath}")
            }

            "sign" -> {
                val privKeyPath = opts["--private-key-file"]
                val privKeyB64 = opts["--private-key"]
                    ?: privKeyPath?.let { File(it).readText().trim() }
                    ?: System.getenv("OFFICINA_VENDOR_PRIVATE_KEY")?.trim()
                    ?: error("Specifica --private-key-file <path> o variabile OFFICINA_VENDOR_PRIVATE_KEY")

                val plan = opts["--plan"] ?: "Piano Officina Pro"
                val key = (opts["--product-key"] ?: "PART-2027-PRO1-0001").uppercase()
                val maxMachines = opts["--max-machines"]?.toIntOrNull() ?: 5
                val days = opts["--days"]?.toLongOrNull() ?: 365L
                val requestCode = opts["--request-code"]?.takeIf { it.isNotBlank() }
                val modulesCsv = opts["--modules"] ?: "kernel-dnc,mod-spare-parts,mod-customers,mod-gcode-diff"
                val modules = modulesCsv.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

                val expiresInstant = Instant.now().plus(Duration.ofDays(days))
                val payload = SignedLicensePayload(
                    productKey = key,
                    planName = plan,
                    maxMachines = maxMachines,
                    expiresAtEpochMs = expiresInstant.toEpochMilli(),
                    expiresAtLabel = dateFmt.format(expiresInstant),
                    boundRequestCode = requestCode,
                    enabledModuleIds = modules,
                    issuedAtLabel = dateFmt.format(Instant.now()),
                )
                val licText = Ed25519LicenseSigner.signCertificate(payload, privKeyB64)
                val outFile = opts["--out"]?.let { File(it) }
                if (outFile != null) {
                    outFile.parentFile?.mkdirs()
                    outFile.writeText(licText, Charsets.UTF_8)
                    println("Certificato .lic firmato salvato in: ${outFile.absolutePath}")
                } else {
                    println(licText)
                }
            }

            else -> {
                println(
                    """
                    Uso LicenseSignerCli:
                      keygen --out <cartella_esterna_al_repo>
                      sign --private-key-file <key> --plan "Piano Enterprise" --product-key PART-8K4M-9X2P-44LQ --max-machines 10 --days 365 --modules kernel-dnc,mod-spare-parts,mod-customers --request-code REQ-XXXX-XXXX --out cliente.lic
                    """.trimIndent(),
                )
            }
        }
    }

    private fun parseArgs(tokens: List<String>): Map<String, String> {
        val map = mutableMapOf<String, String>()
        var i = 0
        while (i < tokens.size) {
            val k = tokens[i]
            if (k.startsWith("--") && i + 1 < tokens.size) {
                map[k] = tokens[i + 1]
                i += 2
            } else {
                i++
            }
        }
        return map
    }
}
