package com.example

import com.example.engine.WidgetNode
import com.example.engine.WidgetOverflowMode
import com.example.engine.WidgetPageSpec
import com.example.engine.WidgetSpec
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Local JVM unit tests for Scriptlet models and serialization.
 */
class ExampleUnitTest {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun widgetSpec_defaultsAndPaginationSerialization_workCorrectly() {
        val spec = WidgetSpec(
            backgroundColor = "#FFFFFF",
            overflowMode = WidgetOverflowMode.PAGES,
            showPageBar = true,
            pages = listOf(
                WidgetPageSpec(
                    title = "пн",
                    children = listOf(
                        WidgetNode.TextNode(text = "08:50 математика"),
                        WidgetNode.ScrollNode(
                            maxHeight = 80f,
                            children = listOf(WidgetNode.TextNode(text = "10:30 физика"))
                        )
                    )
                ),
                WidgetPageSpec(
                    title = "вт",
                    children = listOf(WidgetNode.TextNode(text = "09:00 история"))
                )
            ),
            children = listOf(WidgetNode.TextNode(text = "шапка"))
        )

        val encoded = json.encodeToString(WidgetSpec.serializer(), spec)
        val decoded = json.decodeFromString(WidgetSpec.serializer(), encoded)

        assertEquals(WidgetOverflowMode.PAGES, decoded.overflowMode)
        assertTrue(decoded.showPageBar)
        assertEquals(2, decoded.pages.size)
        assertEquals("пн", decoded.pages[0].title)
        assertTrue(decoded.pages[0].children[1] is WidgetNode.ScrollNode)
        assertEquals(1, decoded.children.size)

        val legacySpec = json.decodeFromString(
            WidgetSpec.serializer(),
            """{"backgroundColor":"#FFFFFF","children":[]}"""
        )
        assertEquals(WidgetOverflowMode.AUTO, legacySpec.overflowMode)
        assertTrue(legacySpec.pages.isEmpty())
    }

    @Test
    fun skillGuide_buildsValidSkillMarkdownAndZip() {
        val md = com.example.mcp.ScriptletSkillGuide.buildSkillMarkdown()
        assertTrue(md.startsWith("---\nname: scriptlet-widgets"))
        assertTrue(md.contains("ListWidget"))
        assertTrue(md.contains("addPage"))
        assertTrue(md.contains("Script.setWidget(w)"))

        val zipBytes = com.example.mcp.ScriptletSkillGuide.buildSkillZipBytes()
        assertTrue(zipBytes.size > 100)
        java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(zipBytes)).use { zis ->
            val entry = zis.nextEntry
            assertEquals("scriptlet/SKILL.md", entry?.name)
            val extracted = zis.readBytes().toString(Charsets.UTF_8)
            assertTrue(extracted.contains("scriptlet-widgets"))
        }
    }

    @Test
    fun widgetGridSize_parses1x1To5x5AndLegacySizes() {
        val parse = com.example.engine.WidgetGridSize.Companion::parse
        assertEquals(com.example.engine.WidgetGridSize(1, 1), parse("1x1"))
        assertEquals(com.example.engine.WidgetGridSize(3, 4), parse("3x4"))
        assertEquals(com.example.engine.WidgetGridSize(4, 3), parse("4×3"))
        assertEquals(com.example.engine.WidgetGridSize(4, 3), parse("4х3"))
        assertEquals(com.example.engine.WidgetGridSize(5, 5), parse("5x5"))
        assertEquals(com.example.engine.WidgetGridSize(5, 5), parse("9x9"))
        assertEquals(com.example.engine.WidgetGridSize(2, 2), parse("small"))
        assertEquals(com.example.engine.WidgetGridSize(4, 2), parse("medium"))
        assertEquals(com.example.engine.WidgetGridSize(4, 4), parse("large"))
        assertEquals("3x4", parse("3×4").storageKey)
        assertEquals("3×4", parse("3x4").displayLabel)
    }

    @Test
    fun svgNode_serializationAndBuiltInIcons_workCorrectly() {
        val svgSpec = WidgetSpec(
            backgroundColor = "#FFFFFF",
            children = listOf(
                WidgetNode.SvgNode(
                    svg = "<svg viewBox='0 0 24 24'><circle cx='12' cy='12' r='10' fill='#FF5500'/></svg>",
                    iconName = "sun",
                    width = 32f,
                    height = 32f,
                    tintColor = "#F59E0B",
                    cornerRadius = 8f,
                    backgroundColor = "#FFFBEB"
                )
            )
        )
        val encoded = json.encodeToString(WidgetSpec.serializer(), svgSpec)
        val decoded = json.decodeFromString(WidgetSpec.serializer(), encoded)
        val node = decoded.children.first() as WidgetNode.SvgNode
        assertEquals("sun", node.iconName)
        assertEquals(32f, node.width, 0.01f)
        assertEquals("#F59E0B", node.tintColor)

        val names = com.example.engine.WidgetIcons.availableNames
        assertTrue(names.contains("sun"))
        assertTrue(names.contains("heart"))
        assertTrue(names.contains("chart"))
        val sunSvg = com.example.engine.WidgetIcons.resolveSvg("sun")
        assertTrue(sunSvg.contains("<svg"))
    }

    @Test
    fun gpl3License_filesExistAndMatchStandardText() {
        val licenseFile = java.io.File("LICENSE.md")
            .takeIf { it.exists() }
            ?: java.io.File("../LICENSE.md")
        assertTrue("LICENSE.md must exist", licenseFile.exists())
        val text = licenseFile.readText(Charsets.UTF_8)
        assertTrue(text.contains("GNU GENERAL PUBLIC LICENSE"))
        assertTrue(text.contains("Version 3, 29 June 2007"))
    }

    @Test
    fun activityApi_manifestGuideAndTemplate_areConfigured() {
        val manifestFile = java.io.File("app/src/main/AndroidManifest.xml")
            .takeIf { it.exists() }
            ?: java.io.File("src/main/AndroidManifest.xml")
        assertTrue(manifestFile.exists())
        assertTrue(manifestFile.readText().contains("android.permission.ACTIVITY_RECOGNITION"))

        val guide = com.example.mcp.ScriptletSkillGuide.SCRIPTLET_INSTRUCTION
        assertTrue(guide.contains("Activity"))
        assertTrue(guide.contains("todaySteps()"))
        assertTrue(guide.contains("Sensors"))
        assertTrue(guide.contains("stepCounter()"))

        val hasActivityTemplate = com.example.data.StarterScripts.templates.any {
            it.id == "activity_steps" && it.code.contains("Activity.summary()")
        }
        assertTrue(hasActivityTemplate)
    }

    @Test
    fun backgroundAndBatteryPermissions_areDeclaredInManifest() {
        val manifestFile = java.io.File("app/src/main/AndroidManifest.xml")
            .takeIf { it.exists() }
            ?: java.io.File("src/main/AndroidManifest.xml")
        assertTrue(manifestFile.exists())
        val xml = manifestFile.readText(Charsets.UTF_8)
        assertTrue(xml.contains("android.permission.FOREGROUND_SERVICE"))
        assertTrue(xml.contains("android.permission.FOREGROUND_SERVICE_HEALTH"))
        assertTrue(xml.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"))
        assertTrue(xml.contains("android.permission.RECEIVE_BOOT_COMPLETED"))
        assertTrue(xml.contains("android:foregroundServiceType=\"dataSync|health\""))
        assertTrue(xml.contains("android:name=\".mcp.BootReceiver\""))
        assertTrue(xml.contains("android.intent.action.BOOT_COMPLETED"))
    }

    @Test
    fun smoothCornerShape_buildsValidOutlineWith77PercentSmoothing() {
        assertEquals(0.77f, com.example.ui.theme.DEFAULT_CORNER_SMOOTHING, 0.0001f)
        val shape = com.example.ui.theme.SmoothRoundedCornerShape(
            cornerRadius = androidx.compose.ui.unit.Dp(28f),
            cornerSmoothing = 0.77f
        )
        assertEquals(0.77f, shape.cornerSmoothing, 0.0001f)
        val geom = com.example.ui.theme.computeCornerGeometry(
            rawRadius = 28f,
            smoothing = 0.77f,
            maxSide = 120f
        )
        assertEquals(28f * 1.77f, geom.p, 0.01f)
        assertTrue(geom.c1 > geom.c2 && geom.c2 > geom.ax)
        assertEquals(90f * (1f - 0.77f), geom.alphaDeg, 0.05f)
    }

    @Test
    fun starterTemplates_preprocessAndPreviewKeys_areValid() {
        val templateKeys = com.example.data.StarterScripts.templates.map { tpl ->
            val preprocessed = com.example.engine.ScriptWidgetEngine.preprocessScriptableCode(tpl.code)
            assertTrue("Template ${tpl.id} must call Script.setWidget", preprocessed.contains("Script.setWidget("))
            com.example.viewmodel.ScriptletViewModel.templatePreviewKey(tpl.id)
        }
        assertEquals(templateKeys.size, templateKeys.toSet().size)

        val starterKeys = com.example.data.StarterScripts.initialStarterEntities().mapIndexed { idx, entity ->
            com.example.viewmodel.ScriptletViewModel.scriptPreviewKey(entity.copy(id = (idx + 1).toLong()))
        }
        assertEquals(starterKeys.size, starterKeys.toSet().size)
    }

    @Test
    fun deterministicDebugKeystore_producesIdenticalCertificateFingerprint() {
        fun buildPkcs12Bytes(seedStr: String): ByteArray {
            val seed = seedStr.toByteArray(Charsets.UTF_8)
            val rng = object : java.security.SecureRandom() {
                private var counter = 0L
                private var buf = ByteArray(0)
                private var pos = 0

                private fun refill() {
                    val md = java.security.MessageDigest.getInstance("SHA-256")
                    md.update(seed)
                    val c = counter++
                    for (i in 0 until 8) {
                        md.update(((c ushr (i * 8)) and 0xFF).toByte())
                    }
                    buf = md.digest()
                    pos = 0
                }

                @Synchronized
                override fun nextBytes(bytes: ByteArray) {
                    for (i in bytes.indices) {
                        if (pos >= buf.size) refill()
                        bytes[i] = buf[pos++]
                    }
                }

                override fun generateSeed(numBytes: Int): ByteArray =
                    ByteArray(numBytes).also { nextBytes(it) }
            }

            fun derLen(len: Int): ByteArray = when {
                len < 128 -> byteArrayOf(len.toByte())
                len < 256 -> byteArrayOf(0x81.toByte(), len.toByte())
                else -> byteArrayOf(0x82.toByte(), (len ushr 8).toByte(), len.toByte())
            }

            fun tlv(tag: Int, content: ByteArray): ByteArray {
                val l = derLen(content.size)
                return byteArrayOf(tag.toByte()) + l + content
            }

            val kpg = java.security.KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048, rng)
            val kp = kpg.generateKeyPair()

            val algId = byteArrayOf(
                0x30, 0x0D, 0x06, 0x09,
                0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x01, 0x0B,
                0x05, 0x00
            )
            val cnAttr = tlv(0x30, byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03) + tlv(0x0C, "Android Debug".toByteArray(Charsets.UTF_8)))
            val name = tlv(0x30, tlv(0x31, cnAttr))
            val validity = tlv(
                0x30,
                tlv(0x17, "250101000000Z".toByteArray(Charsets.US_ASCII)) +
                    tlv(0x17, "491231235959Z".toByteArray(Charsets.US_ASCII))
            )
            val version = byteArrayOf(0xA0.toByte(), 0x03, 0x02, 0x01, 0x02)
            val serial = byteArrayOf(0x02, 0x01, 0x01)
            val tbs = tlv(0x30, version + serial + algId + name + validity + name + kp.public.encoded)

            val sig = java.security.Signature.getInstance("SHA256withRSA").run {
                initSign(kp.private)
                update(tbs)
                sign()
            }
            val certDer = tlv(0x30, tbs + algId + tlv(0x03, byteArrayOf(0x00) + sig))
            val cert = java.security.cert.CertificateFactory.getInstance("X.509")
                .generateCertificate(java.io.ByteArrayInputStream(certDer))

            val ks = java.security.KeyStore.getInstance("PKCS12")
            ks.load(null, null)
            ks.setKeyEntry("androiddebugkey", kp.private, "android".toCharArray(), arrayOf(cert))
            return java.io.ByteArrayOutputStream().also { ks.store(it, "android".toCharArray()) }.toByteArray()
        }

        val ksBytes1 = buildPkcs12Bytes("zaplessen/scriptlet:scriptlet-debug-v1")
        val ksBytes2 = buildPkcs12Bytes("zaplessen/scriptlet:scriptlet-debug-v1")

        fun certSha256(ksBytes: ByteArray): String {
            val ks = java.security.KeyStore.getInstance("PKCS12")
            ks.load(java.io.ByteArrayInputStream(ksBytes), "android".toCharArray())
            val cert = ks.getCertificate("androiddebugkey")
            val digest = java.security.MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return digest.joinToString(":") { "%02X".format(it) }
        }

        assertEquals(certSha256(ksBytes1), certSha256(ksBytes2))
    }
}



