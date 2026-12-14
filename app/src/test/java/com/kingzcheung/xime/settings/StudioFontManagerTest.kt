package com.kingzcheung.xime.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class StudioFontManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildSfntBytes(sfntVersion: Int, tableTags: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.writeInt(sfntVersion)
            dos.writeShort(tableTags.size)
            dos.writeShort(0)
            dos.writeShort(0)
            dos.writeShort(0)
            for (tag in tableTags) {
                require(tag.length == 4)
                for (c in tag) dos.writeByte(c.code)
                dos.writeInt(0) // checkSum
                dos.writeInt(0) // offset
                dos.writeInt(0) // length
            }
        }
        return out.toByteArray()
    }

    private fun buildTtcBytes(vararg fonts: ByteArray): ByteArray {
        val headerLen = 12 + fonts.size * 4
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.writeBytes("ttcf")
            dos.writeShort(1) // majorVersion
            dos.writeShort(0) // minorVersion
            dos.writeInt(fonts.size)
            var offset = headerLen
            for (font in fonts) {
                dos.writeInt(offset)
                offset += font.size
            }
            for (font in fonts) {
                dos.write(font)
            }
        }
        return out.toByteArray()
    }

    private fun writeTempFont(name: String, bytes: ByteArray): File =
        tempFolder.newFile(name).apply { writeBytes(bytes) }

    @Test
    fun detectsStandardMonochromeTrueTypeAndOtfAsNonColor() {
        val ttf = writeTempFont("mono.ttf", buildSfntBytes(0x00010000, listOf("cmap", "glyf", "head", "loca", "name")))
        val otf = writeTempFont("mono.otf", buildSfntBytes(0x4F54544F, listOf("CFF ", "cmap", "head", "name")))
        assertFalse(StudioFontManager.isColorFontFile(ttf))
        assertFalse(StudioFontManager.isColorFontFile(otf))
    }

    @Test
    fun detectsAllOpenTypeColorFontFormats() {
        val colr = writeTempFont("colr.ttf", buildSfntBytes(0x00010000, listOf("cmap", "COLR", "CPAL", "head")))
        val svg = writeTempFont("svg.otf", buildSfntBytes(0x4F54544F, listOf("CFF ", "SVG ", "head")))
        val cbdt = writeTempFont("cbdt.ttf", buildSfntBytes(0x00010000, listOf("CBDT", "CBLC", "head")))
        val sbix = writeTempFont("sbix.ttf", buildSfntBytes(0x00010000, listOf("glyf", "head", "sbix")))

        assertTrue(StudioFontManager.isColorFontFile(colr))
        assertTrue(StudioFontManager.isColorFontFile(svg))
        assertTrue(StudioFontManager.isColorFontFile(cbdt))
        assertTrue(StudioFontManager.isColorFontFile(sbix))
    }

    @Test
    fun detectsColorFontInsideTtcCollection() {
        val monoFace = buildSfntBytes(0x00010000, listOf("cmap", "glyf", "head"))
        val colorFace = buildSfntBytes(0x00010000, listOf("cmap", "COLR", "CPAL", "head"))

        val monoTtc = writeTempFont("mono.ttc", buildTtcBytes(monoFace, monoFace))
        val mixedTtc = writeTempFont("mixed.ttc", buildTtcBytes(monoFace, colorFace))

        assertFalse(StudioFontManager.isColorFontFile(monoTtc))
        assertTrue(StudioFontManager.isColorFontFile(mixedTtc))
    }

    @Test
    fun rejectsInvalidOrMissingFilesSafely() {
        val garbage = writeTempFont("bad.ttf", byteArrayOf(1, 2, 3, 4, 5))
        assertFalse(StudioFontManager.isColorFontFile(garbage))
        assertFalse(StudioFontManager.isColorFontFile(null))
        assertFalse(StudioFontManager.isColorFontFile(File(tempFolder.root, "missing.ttf")))
    }
}
