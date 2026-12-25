package com.mazokazorb.ikarifiles

import com.mazokazorb.ikarifiles.archive.ArchiveManager
import com.mazokazorb.ikarifiles.archive.ArchiveSplitHelper
import com.mazokazorb.ikarifiles.archive.IsoReader
import com.mazokazorb.ikarifiles.storage.DateFilter
import com.mazokazorb.ikarifiles.storage.FileSearchHelper
import com.mazokazorb.ikarifiles.audio.QueueMath
import com.mazokazorb.ikarifiles.ftp.QrHelper
import com.mazokazorb.ikarifiles.model.FileCategory
import com.mazokazorb.ikarifiles.model.classifyExtension
import com.mazokazorb.ikarifiles.ui.screens.computeBatchRenamedName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class IkariFilesUnitTests {

    @Test
    fun classifyExtension_recognizesAllCoreCategories() {
        assertEquals(FileCategory.VIDEO, classifyExtension("mp4"))
        assertEquals(FileCategory.VIDEO, classifyExtension("MKV"))
        assertEquals(FileCategory.AUDIO, classifyExtension("mp3"))
        assertEquals(FileCategory.AUDIO, classifyExtension("flac"))
        assertEquals(FileCategory.IMAGE, classifyExtension("png"))
        assertEquals(FileCategory.PDF, classifyExtension("pdf"))
        assertEquals(FileCategory.ARCHIVE, classifyExtension("zip"))
        assertEquals(FileCategory.ARCHIVE, classifyExtension("7z"))
        assertEquals(FileCategory.APK, classifyExtension("apk"))
        assertEquals(FileCategory.DOCUMENT, classifyExtension("epub"))
        assertEquals(FileCategory.TEXT, classifyExtension("kt"))
        assertEquals(FileCategory.OTHER, classifyExtension("unknownext"))
    }

    @Test
    fun parseFtpUrl_supportsFtpFtpsAndInitialPath() {
        val plain = QrHelper.parseFtpUrl("ftp://USER:1234@192.168.1.101:2121/musicas")
        assertNotNull(plain)
        assertEquals("192.168.1.101", plain!!.host)
        assertEquals(2121, plain.port)
        assertEquals("USER", plain.username)
        assertEquals("1234", plain.password)
        assertFalse(plain.useFtps)
        assertFalse(plain.anonymous)
        assertEquals("/musicas", plain.initialPath)

        val secure = QrHelper.parseFtpUrl("ftps://10.0.0.5:990")
        assertNotNull(secure)
        assertTrue(secure!!.useFtps)
        assertTrue(secure.anonymous)
        assertEquals(990, secure.port)
        assertEquals("/", secure.initialPath)
    }

    @Test
    fun queueMath_updatesCurrentIndexOnMove() {
        assertEquals(3, QueueMath.indexAfterMove(currentIndex = 1, fromIndex = 1, toIndex = 3))
        assertEquals(0, QueueMath.indexAfterMove(currentIndex = 1, fromIndex = 0, toIndex = 2))
        assertEquals(2, QueueMath.indexAfterMove(currentIndex = 1, fromIndex = 3, toIndex = 0))
        assertEquals(1, QueueMath.indexAfterMove(currentIndex = 1, fromIndex = 2, toIndex = 4))
    }

    @Test
    fun queueMath_updatesCurrentIndexOnRemove() {
        assertEquals(0, QueueMath.indexAfterRemove(currentIndex = 1, removedIndex = 0, newSize = 3))
        assertEquals(1, QueueMath.indexAfterRemove(currentIndex = 1, removedIndex = 2, newSize = 3))
        assertEquals(1, QueueMath.indexAfterRemove(currentIndex = 2, removedIndex = 2, newSize = 2))
        assertEquals(0, QueueMath.indexAfterRemove(currentIndex = 0, removedIndex = 0, newSize = 0))
    }

    @Test
    fun batchRename_appliesPrefixSuffixReplaceAndNumbering() {
        val f = File("/tmp/foto antiga.jpg")
        val renamed = computeBatchRenamedName(
            original = f,
            index = 0,
            prefix = "viagem_",
            suffix = "_edit",
            findText = "antiga",
            replaceText = "nova",
            addNumbering = true
        )
        assertEquals("viagem_foto nova_edit_001.jpg", renamed)
    }

    @Test
    fun classifyExtension_recognizesNewArchiveAndBundleFormats() {
        assertEquals(FileCategory.ARCHIVE, classifyExtension("iso"))
        assertEquals(FileCategory.ARCHIVE, classifyExtension("arj"))
        assertEquals(FileCategory.ARCHIVE, classifyExtension("lz4"))
        assertEquals(FileCategory.ARCHIVE, classifyExtension("mtz"))
        assertEquals(FileCategory.ARCHIVE, classifyExtension("001"))
        assertEquals(FileCategory.ARCHIVE, classifyExtension("z01"))
        assertEquals(FileCategory.APK, classifyExtension("apkm"))
        assertTrue(ArchiveSplitHelper.isZipLike("tema.mtz"))
        assertTrue(ArchiveSplitHelper.isZipLike("pacote.apkm"))
    }

    @Test
    fun archiveSplitHelper_detectsAndAssemblesNumericVolumes() {
        val dir = kotlin.io.path.createTempDirectory("ikari_split_test").toFile()
        try {
            val part1 = File(dir, "backup.zip.001").apply { writeText("AB") }
            val part2 = File(dir, "backup.zip.002").apply { writeText("CD") }
            assertTrue(ArchiveSplitHelper.isNumericSplitVolume(part1.name))
            assertEquals("backup.zip", ArchiveSplitHelper.baseArchiveName(part1.name))
            assertEquals("backup", ArchiveSplitHelper.suggestedExtractFolderName("backup.zip.001"))
            assertEquals("projeto", ArchiveSplitHelper.suggestedExtractFolderName("projeto.tar.gz"))
            assertEquals("logs", ArchiveSplitHelper.suggestedExtractFolderName("logs.tar.bz2"))
            assertEquals("dump", ArchiveSplitHelper.suggestedExtractFolderName("dump.tar.lz4"))
            assertEquals("sistema", ArchiveSplitHelper.suggestedExtractFolderName("sistema.iso"))
            val vols = ArchiveSplitHelper.collectNumericVolumes(part1)
            assertEquals(listOf(part1, part2), vols)
            val joined = ArchiveSplitHelper.assembleToTemp(vols, File(dir, "tmp"))
            assertEquals("ABCD", joined.readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun archiveManager_compressesAndTestsTarBz2AndTarLz4() {
        val dir = kotlin.io.path.createTempDirectory("ikari_arc_test").toFile()
        try {
            val src = File(dir, "nota.txt").apply { writeText("IkariFiles v2.2.0 offline test!") }
            for (fmt in listOf(ArchiveManager.Format.TAR_BZ2, ArchiveManager.Format.TAR_LZ4, ArchiveManager.Format.ZIP)) {
                val out = File(dir, "pacote.${fmt.ext}")
                ArchiveManager.compress(listOf(src), out, fmt)
                assertTrue("${fmt.ext} should exist", out.exists() && out.length() > 0L)
                val entries = ArchiveManager.listEntries(out)
                assertTrue(entries.any { it.name.endsWith("nota.txt") })
                val tr = ArchiveManager.testArchive(out)
                assertTrue("${fmt.ext} integrity failed: ${tr.failedEntries}", tr.allOk)
                assertEquals(1, tr.okFiles)
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun fileSearchHelper_matchesContentAndDateFilters() {
        val dir = kotlin.io.path.createTempDirectory("ikari_search_test").toFile()
        try {
            val now = System.currentTimeMillis()
            val note = File(dir, "notas.txt").apply {
                writeText("lista de compras: cafe e pao")
                setLastModified(now - 2L * 60L * 60L * 1000L)
            }
            val oldNote = File(dir, "antigo.txt").apply {
                writeText("cafe antigo")
                setLastModified(now - 45L * 24L * 60L * 60L * 1000L)
            }
            assertFalse(FileSearchHelper.matches(note, "cafe", searchContent = false, dateFilter = DateFilter.ALL, nowMs = now))
            assertTrue(FileSearchHelper.matches(note, "cafe", searchContent = true, dateFilter = DateFilter.TODAY, nowMs = now))
            assertFalse(FileSearchHelper.matches(oldNote, "cafe", searchContent = true, dateFilter = DateFilter.MONTH, nowMs = now))
            assertTrue(FileSearchHelper.matches(oldNote, "cafe", searchContent = true, dateFilter = DateFilter.ALL, nowMs = now))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun isoReader_listsExtractsAndVerifiesSyntheticIso9660() {
        val dir = kotlin.io.path.createTempDirectory("ikari_iso_test").toFile()
        try {
            val sectorSize = 2048
            val isoBytes = ByteArray(sectorSize * 20)
            // Sector 16: Primary Volume Descriptor
            val pvd = 16 * sectorSize
            isoBytes[pvd] = 1
            "CD001".toByteArray(Charsets.US_ASCII).copyInto(isoBytes, pvd + 1)
            isoBytes[pvd + 6] = 1
            // Root directory record at offset 156: points to sector 18, size 2048
            val rootRec = pvd + 156
            isoBytes[rootRec] = 34
            writeLe32(isoBytes, rootRec + 2, 18)
            writeLe32(isoBytes, rootRec + 10, sectorSize)
            isoBytes[rootRec + 25] = 0x02 // directory
            isoBytes[rootRec + 32] = 1
            isoBytes[rootRec + 33] = 0

            // Sector 17: Terminator
            val term = 17 * sectorSize
            isoBytes[term] = 0xFF.toByte()
            "CD001".toByteArray(Charsets.US_ASCII).copyInto(isoBytes, term + 1)

            // Sector 18: Root directory containing HELLO.TXT;1 at sector 19
            val payload = "Ola ISO-9660!".toByteArray(Charsets.UTF_8)
            val dOff = 18 * sectorSize
            val nameBytes = "HELLO.TXT;1".toByteArray(Charsets.US_ASCII)
            val recLen = 33 + nameBytes.size + (if (nameBytes.size % 2 == 0) 1 else 0)
            isoBytes[dOff] = recLen.toByte()
            writeLe32(isoBytes, dOff + 2, 19)
            writeLe32(isoBytes, dOff + 10, payload.size)
            isoBytes[dOff + 25] = 0x00 // file
            isoBytes[dOff + 32] = nameBytes.size.toByte()
            nameBytes.copyInto(isoBytes, dOff + 33)

            // Sector 19: File payload
            payload.copyInto(isoBytes, 19 * sectorSize)

            val isoFile = File(dir, "teste.iso").apply { writeBytes(isoBytes) }
            val entries = IsoReader.listEntries(isoFile)
            assertEquals(1, entries.size)
            assertEquals("HELLO.TXT", entries.first().name)
            assertTrue(IsoReader.verify(isoFile).allOk)

            val outDir = File(dir, "out")
            IsoReader.extract(isoFile, outDir, want = { true })
            assertEquals("Ola ISO-9660!", File(outDir, "HELLO.TXT").readText())
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun writeLe32(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}
