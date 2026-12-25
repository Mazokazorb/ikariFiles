package com.mazokazorb.ikarifiles.archive

import com.github.junrar.Archive
import com.mazokazorb.ikarifiles.model.ArchiveEntryItem
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.apache.commons.compress.archivers.arj.ArjArchiveInputStream
import org.apache.commons.compress.archivers.sevenz.SevenZArchiveEntry
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZMethod
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorInputStream
import org.apache.commons.compress.compressors.lz4.FramedLZ4CompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

object ArchiveManager {

    enum class Format(val ext: String, val label: String) {
        ZIP("zip", "ZIP"),
        SEVEN_Z("7z", "7Z (LZMA2)"),
        TAR("tar", "TAR"),
        TAR_GZ("tar.gz", "TAR.GZ"),
        TAR_BZ2("tar.bz2", "TAR.BZ2"),
        TAR_XZ("tar.xz", "TAR.XZ"),
        TAR_LZ4("tar.lz4", "TAR.LZ4")
    }

    private fun isZipLike(name: String): Boolean = ArchiveSplitHelper.isZipLike(name)

    /**
     * Resolves split volumes (`.z01` -> `.zip`, or `.001`+ -> temp assembled archive) before
     * running [block], and guarantees cleanup of any temporary joined archive.
     */
    private fun <T> withResolvedArchive(archive: File, block: (File, String) -> T): T {
        val header = ArchiveSplitHelper.resolveZipSplitHeader(archive)
        if (ArchiveSplitHelper.isNumericSplitVolume(header.name)) {
            val volumes = ArchiveSplitHelper.collectNumericVolumes(header)
            if (volumes.size > 1) {
                val tmpDir = File(header.parentFile ?: File("/tmp"), ".ikari_split_tmp")
                val joined = ArchiveSplitHelper.assembleToTemp(volumes, tmpDir)
                return try {
                    val baseLower = ArchiveSplitHelper.baseArchiveName(header.name).lowercase()
                    block(joined, baseLower)
                } finally {
                    joined.delete()
                    if (tmpDir.listFiles().isNullOrEmpty()) tmpDir.delete()
                }
            }
            return block(header, ArchiveSplitHelper.baseArchiveName(header.name).lowercase())
        }
        return block(header, header.name.lowercase())
    }

    fun listEntries(archive: File, password: String? = null): List<ArchiveEntryItem> {
        return withResolvedArchive(archive) { target, name ->
            val pwdChars = password?.takeIf { it.isNotEmpty() }?.toCharArray()
            when {
                isZipLike(name) -> {
                    val zf = if (pwdChars != null) Zip4jFile(target, pwdChars) else Zip4jFile(target)
                    zf.fileHeaders.map { h ->
                        ArchiveEntryItem(
                            name = h.fileName,
                            isDirectory = h.isDirectory,
                            sizeBytes = h.uncompressedSize,
                            compressedBytes = h.compressedSize,
                            isEncrypted = h.isEncrypted
                        )
                    }
                }
                name.endsWith(".7z") -> {
                    val out = mutableListOf<ArchiveEntryItem>()
                    val sz = if (pwdChars != null) SevenZFile(target, pwdChars) else SevenZFile(target)
                    sz.use { z ->
                        while (true) {
                            val e = z.nextEntry ?: break
                            out.add(ArchiveEntryItem(e.name, e.isDirectory, e.size, -1L))
                        }
                    }
                    out
                }
                name.endsWith(".rar") || name.endsWith(".cbr") -> {
                    val rar = if (!password.isNullOrEmpty()) Archive(target, password) else Archive(target)
                    rar.use { r ->
                        r.fileHeaders.map { h ->
                            ArchiveEntryItem(
                                name = h.fileName.replace('\\', '/'),
                                isDirectory = h.isDirectory,
                                sizeBytes = h.fullUnpackSize,
                                compressedBytes = h.fullPackSize,
                                isEncrypted = h.isEncrypted
                            )
                        }
                    }
                }
                name.endsWith(".iso") -> IsoReader.listEntries(target)
                name.endsWith(".arj") -> {
                    val out = mutableListOf<ArchiveEntryItem>()
                    ArjArchiveInputStream(BufferedInputStream(FileInputStream(target))).use { ais ->
                        while (true) {
                            val e = ais.nextEntry ?: break
                            out.add(ArchiveEntryItem(e.name.replace('\\', '/'), e.isDirectory, e.size, -1L))
                        }
                    }
                    out
                }
                name.endsWith(".tar.gz") || name.endsWith(".tgz") ->
                    listTar(GzipCompressorInputStream(BufferedInputStream(FileInputStream(target))))
                name.endsWith(".tar.bz2") || name.endsWith(".tbz2") ->
                    listTar(BZip2CompressorInputStream(BufferedInputStream(FileInputStream(target))))
                name.endsWith(".tar.xz") || name.endsWith(".txz") ->
                    listTar(XZCompressorInputStream(BufferedInputStream(FileInputStream(target))))
                name.endsWith(".tar.lz4") || name.endsWith(".tlz4") ->
                    listTar(FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(target))))
                name.endsWith(".tar") ->
                    listTar(BufferedInputStream(FileInputStream(target)))
                name.endsWith(".lz4") -> listOf(
                    ArchiveEntryItem(
                        name = target.name.removeSuffix(".lz4").ifBlank { "dados" },
                        isDirectory = false,
                        sizeBytes = -1L,
                        compressedBytes = target.length()
                    )
                )
                else -> throw UnsupportedOperationException("Formato não suportado: ${archive.extension}")
            }
        }
    }

    private fun listTar(stream: InputStream): List<ArchiveEntryItem> =
        ArchiveStreamHelpers.listTar(stream)

    fun extract(
        archive: File,
        destDir: File,
        selectedNames: Set<String>? = null, // null = extract all
        password: String? = null,
        onProgress: (String) -> Unit = {}
    ) {
        destDir.mkdirs()
        val destCanonical = destDir.canonicalPath + File.separator
        val pwdChars = password?.takeIf { it.isNotEmpty() }?.toCharArray()

        fun want(entryName: String): Boolean {
            if (selectedNames == null) return true
            val norm = entryName.replace('\\', '/')
            return selectedNames.any { sel ->
                val s = sel.replace('\\', '/')
                norm == s || norm.startsWith(s.trimEnd('/') + "/")
            }
        }

        withResolvedArchive(archive) { target, name ->
            when {
                isZipLike(name) -> {
                    val zf = if (pwdChars != null) Zip4jFile(target, pwdChars) else Zip4jFile(target)
                    if (selectedNames == null) {
                        zf.extractAll(destDir.absolutePath)
                    } else {
                        zf.fileHeaders.filter { want(it.fileName) }.forEach { h ->
                            onProgress(h.fileName)
                            zf.extractFile(h, destDir.absolutePath)
                        }
                    }
                }
                name.endsWith(".7z") -> {
                    val sz = if (pwdChars != null) SevenZFile(target, pwdChars) else SevenZFile(target)
                    sz.use { z ->
                        val buf = ByteArray(65536)
                        while (true) {
                            val e = z.nextEntry ?: break
                            if (!want(e.name)) continue
                            val outFile = File(destDir, e.name)
                            if (!outFile.canonicalPath.startsWith(destCanonical)) continue
                            onProgress(e.name)
                            if (e.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    while (true) {
                                        val read = z.read(buf)
                                        if (read <= 0) break
                                        fos.write(buf, 0, read)
                                    }
                                }
                            }
                        }
                    }
                }
                name.endsWith(".rar") || name.endsWith(".cbr") -> {
                    val rar = if (!password.isNullOrEmpty()) Archive(target, password) else Archive(target)
                    rar.use { r ->
                        r.fileHeaders.forEach { h ->
                            val norm = h.fileName.replace('\\', '/')
                            if (!want(norm)) return@forEach
                            val outFile = File(destDir, norm)
                            if (!outFile.canonicalPath.startsWith(destCanonical)) return@forEach
                            onProgress(norm)
                            if (h.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos -> r.extractFile(h, fos) }
                            }
                        }
                    }
                }
                name.endsWith(".iso") -> IsoReader.extract(target, destDir, ::want, onProgress)
                name.endsWith(".arj") -> {
                    ArjArchiveInputStream(BufferedInputStream(FileInputStream(target))).use { ais ->
                        while (true) {
                            val e = ais.nextEntry ?: break
                            val norm = e.name.replace('\\', '/')
                            if (!want(norm)) continue
                            val outFile = File(destDir, norm)
                            if (!outFile.canonicalPath.startsWith(destCanonical)) continue
                            onProgress(norm)
                            if (e.isDirectory) {
                                outFile.mkdirs()
                            } else {
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos -> ais.copyTo(fos, 65536) }
                            }
                        }
                    }
                }
                name.endsWith(".tar.gz") || name.endsWith(".tgz") ->
                    extractTar(GzipCompressorInputStream(BufferedInputStream(FileInputStream(target))), destDir, ::want, onProgress)
                name.endsWith(".tar.bz2") || name.endsWith(".tbz2") ->
                    extractTar(BZip2CompressorInputStream(BufferedInputStream(FileInputStream(target))), destDir, ::want, onProgress)
                name.endsWith(".tar.xz") || name.endsWith(".txz") ->
                    extractTar(XZCompressorInputStream(BufferedInputStream(FileInputStream(target))), destDir, ::want, onProgress)
                name.endsWith(".tar.lz4") || name.endsWith(".tlz4") ->
                    extractTar(FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(target))), destDir, ::want, onProgress)
                name.endsWith(".tar") ->
                    extractTar(BufferedInputStream(FileInputStream(target)), destDir, ::want, onProgress)
                name.endsWith(".lz4") -> {
                    val outName = target.name.removeSuffix(".lz4").ifBlank { "dados" }
                    val outFile = File(destDir, outName)
                    if (outFile.canonicalPath.startsWith(destCanonical)) {
                        onProgress(outName)
                        FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(target))).use { inp ->
                            FileOutputStream(outFile).use { fos -> inp.copyTo(fos, 65536) }
                        }
                    }
                }
                else -> throw UnsupportedOperationException("Formato não suportado: ${archive.extension}")
            }
        }
    }

    /**
     * Reads every entry stream in [archive] without writing to disk, reporting verified vs. failed files.
     */
    fun testArchive(
        archive: File,
        password: String? = null,
        onProgress: (String) -> Unit = {}
    ): ArchiveTestResult {
        val pwdChars = password?.takeIf { it.isNotEmpty() }?.toCharArray()
        val buf = ByteArray(65536)
        val sink = object : OutputStream() {
            override fun write(b: Int) {}
            override fun write(b: ByteArray, off: Int, len: Int) {}
        }

        return withResolvedArchive(archive) { target, name ->
            when {
                isZipLike(name) -> {
                    val zf = if (pwdChars != null) Zip4jFile(target, pwdChars) else Zip4jFile(target)
                    val headers = zf.fileHeaders.filter { !it.isDirectory }
                    var ok = 0
                    val failed = mutableListOf<String>()
                    for (h in headers) {
                        onProgress(h.fileName)
                        val pass = runCatching {
                            zf.getInputStream(h).use { inp ->
                                while (true) {
                                    if (inp.read(buf) <= 0) break
                                }
                            }
                        }.isSuccess
                        if (pass) ok++ else failed.add(h.fileName)
                    }
                    ArchiveTestResult(headers.size, ok, failed)
                }
                name.endsWith(".7z") -> {
                    val sz = if (pwdChars != null) SevenZFile(target, pwdChars) else SevenZFile(target)
                    var total = 0
                    var ok = 0
                    val failed = mutableListOf<String>()
                    sz.use { z ->
                        while (true) {
                            val e = z.nextEntry ?: break
                            if (e.isDirectory) continue
                            total++
                            onProgress(e.name)
                            val pass = runCatching {
                                while (true) {
                                    if (z.read(buf) <= 0) break
                                }
                            }.isSuccess
                            if (pass) ok++ else failed.add(e.name)
                        }
                    }
                    ArchiveTestResult(total, ok, failed)
                }
                name.endsWith(".rar") || name.endsWith(".cbr") -> {
                    val rar = if (!password.isNullOrEmpty()) Archive(target, password) else Archive(target)
                    var total = 0
                    var ok = 0
                    val failed = mutableListOf<String>()
                    rar.use { r ->
                        for (h in r.fileHeaders) {
                            if (h.isDirectory) continue
                            total++
                            onProgress(h.fileName)
                            val pass = runCatching { r.extractFile(h, sink) }.isSuccess
                            if (pass) ok++ else failed.add(h.fileName)
                        }
                    }
                    ArchiveTestResult(total, ok, failed)
                }
                name.endsWith(".iso") -> IsoReader.verify(target, onProgress)
                name.endsWith(".arj") -> {
                    var total = 0
                    var ok = 0
                    val failed = mutableListOf<String>()
                    ArjArchiveInputStream(BufferedInputStream(FileInputStream(target))).use { ais ->
                        while (true) {
                            val e = ais.nextEntry ?: break
                            if (e.isDirectory) continue
                            total++
                            onProgress(e.name)
                            val pass = runCatching {
                                while (true) {
                                    if (ais.read(buf) <= 0) break
                                }
                            }.isSuccess
                            if (pass) ok++ else failed.add(e.name)
                        }
                    }
                    ArchiveTestResult(total, ok, failed)
                }
                name.endsWith(".tar.gz") || name.endsWith(".tgz") ->
                    testTar(GzipCompressorInputStream(BufferedInputStream(FileInputStream(target))), onProgress)
                name.endsWith(".tar.bz2") || name.endsWith(".tbz2") ->
                    testTar(BZip2CompressorInputStream(BufferedInputStream(FileInputStream(target))), onProgress)
                name.endsWith(".tar.xz") || name.endsWith(".txz") ->
                    testTar(XZCompressorInputStream(BufferedInputStream(FileInputStream(target))), onProgress)
                name.endsWith(".tar.lz4") || name.endsWith(".tlz4") ->
                    testTar(FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(target))), onProgress)
                name.endsWith(".tar") ->
                    testTar(BufferedInputStream(FileInputStream(target)), onProgress)
                name.endsWith(".lz4") -> {
                    onProgress(target.name)
                    val pass = runCatching {
                        FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(target))).use { inp ->
                            while (true) {
                                if (inp.read(buf) <= 0) break
                            }
                        }
                    }.isSuccess
                    ArchiveTestResult(1, if (pass) 1 else 0, if (pass) emptyList() else listOf(target.name))
                }
                else -> throw UnsupportedOperationException("Formato não suportado para teste: ${archive.extension}")
            }
        }
    }

    private fun testTar(stream: InputStream, onProgress: (String) -> Unit): ArchiveTestResult =
        ArchiveStreamHelpers.testTar(stream, onProgress)

    private fun extractTar(
        stream: InputStream,
        destDir: File,
        want: (String) -> Boolean,
        onProgress: (String) -> Unit
    ) = ArchiveStreamHelpers.extractTar(stream, destDir, want, onProgress)

    /**
     * Removes selected entries directly from the archive WITHOUT extracting everything for the user.
     * ZIP/APK/MTZ use zip4j in-place removal; 7Z/TAR variants perform atomic stream repack.
     */
    fun deleteEntries(
        archive: File,
        entriesToRemove: Set<String>,
        password: String? = null
    ) {
        if (entriesToRemove.isEmpty()) return
        val name = archive.name.lowercase()
        val pwdChars = password?.takeIf { it.isNotEmpty() }?.toCharArray()

        fun shouldDrop(entryName: String): Boolean {
            val norm = entryName.replace('\\', '/')
            return entriesToRemove.any { sel ->
                val s = sel.replace('\\', '/')
                norm == s || norm.startsWith(s.trimEnd('/') + "/")
            }
        }

        when {
            isZipLike(name) -> {
                val zf = if (pwdChars != null) Zip4jFile(archive, pwdChars) else Zip4jFile(archive)
                val headers = zf.fileHeaders.filter { shouldDrop(it.fileName) }.map { it.fileName }
                headers.forEach { h -> runCatching { zf.removeFile(h) } }
            }
            name.endsWith(".7z") -> {
                val tmp = File(archive.parentFile, ".tmp_${System.currentTimeMillis()}_${archive.name}")
                val szIn = if (pwdChars != null) SevenZFile(archive, pwdChars) else SevenZFile(archive)
                try {
                    szIn.use { input ->
                        SevenZOutputFile(tmp).use { output ->
                            output.setContentCompression(SevenZMethod.LZMA2)
                            val buf = ByteArray(65536)
                            while (true) {
                                val e = input.nextEntry ?: break
                                if (shouldDrop(e.name)) continue
                                val outEntry = SevenZArchiveEntry().apply {
                                    this.name = e.name
                                    this.isDirectory = e.isDirectory
                                    this.lastModifiedDate = e.lastModifiedDate
                                }
                                output.putArchiveEntry(outEntry)
                                if (!e.isDirectory) {
                                    while (true) {
                                        val r = input.read(buf)
                                        if (r <= 0) break
                                        output.write(buf, 0, r)
                                    }
                                }
                                output.closeArchiveEntry()
                            }
                        }
                    }
                    if (!archive.delete() || !tmp.renameTo(archive)) {
                        tmp.copyTo(archive, overwrite = true)
                        tmp.delete()
                    }
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            }
            name.endsWith(".tar") || name.endsWith(".tar.gz") || name.endsWith(".tgz") ||
                name.endsWith(".tar.bz2") || name.endsWith(".tbz2") ||
                name.endsWith(".tar.xz") || name.endsWith(".txz") ||
                name.endsWith(".tar.lz4") || name.endsWith(".tlz4") -> {
                val tmp = File(archive.parentFile, ".tmp_${System.currentTimeMillis()}_${archive.name}")
                val inStream: InputStream = when {
                    name.endsWith(".tar.gz") || name.endsWith(".tgz") -> GzipCompressorInputStream(BufferedInputStream(FileInputStream(archive)))
                    name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archive)))
                    name.endsWith(".tar.xz") || name.endsWith(".txz") -> XZCompressorInputStream(BufferedInputStream(FileInputStream(archive)))
                    name.endsWith(".tar.lz4") || name.endsWith(".tlz4") -> FramedLZ4CompressorInputStream(BufferedInputStream(FileInputStream(archive)))
                    else -> BufferedInputStream(FileInputStream(archive))
                }
                val outStream: OutputStream = when {
                    name.endsWith(".tar.gz") || name.endsWith(".tgz") -> GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(tmp)))
                    name.endsWith(".tar.bz2") || name.endsWith(".tbz2") -> BZip2CompressorOutputStream(BufferedOutputStream(FileOutputStream(tmp)))
                    name.endsWith(".tar.xz") || name.endsWith(".txz") -> XZCompressorOutputStream(BufferedOutputStream(FileOutputStream(tmp)))
                    name.endsWith(".tar.lz4") || name.endsWith(".tlz4") -> FramedLZ4CompressorOutputStream(BufferedOutputStream(FileOutputStream(tmp)))
                    else -> BufferedOutputStream(FileOutputStream(tmp))
                }
                try {
                    TarArchiveInputStream(inStream).use { tis ->
                        TarArchiveOutputStream(outStream).apply {
                            setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                        }.use { tos ->
                            while (true) {
                                val e = tis.nextTarEntry ?: break
                                if (shouldDrop(e.name)) continue
                                tos.putArchiveEntry(e)
                                if (!e.isDirectory) tis.copyTo(tos, 65536)
                                tos.closeArchiveEntry()
                            }
                        }
                    }
                    if (!archive.delete() || !tmp.renameTo(archive)) {
                        tmp.copyTo(archive, overwrite = true)
                        tmp.delete()
                    }
                } finally {
                    if (tmp.exists()) tmp.delete()
                }
            }
            name.endsWith(".rar") || name.endsWith(".cbr") -> {
                throw UnsupportedOperationException(
                    "Remoção interna em arquivos .RAR não é permitida pelo formato proprietário (WinRAR). " +
                        "Você pode extrair os itens desejados ou recompactar em ZIP/7Z."
                )
            }
            name.endsWith(".iso") || name.endsWith(".arj") -> {
                throw UnsupportedOperationException("Edição interna não é suportada para imagens ISO/ARJ (somente leitura).")
            }
            else -> throw UnsupportedOperationException("Formato não suportado para edição.")
        }
    }

    fun compress(
        sources: List<File>,
        outputFile: File,
        format: Format,
        password: String? = null,
        splitSizeBytes: Long = 0L,
        onProgress: (String) -> Unit = {}
    ) {
        outputFile.parentFile?.mkdirs()
        when (format) {
            Format.ZIP -> {
                val zf = if (!password.isNullOrEmpty()) Zip4jFile(outputFile, password.toCharArray()) else Zip4jFile(outputFile)
                val params = ZipParameters().apply {
                    if (!password.isNullOrEmpty()) {
                        isEncryptFiles = true
                        encryptionMethod = EncryptionMethod.AES
                        aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                    }
                }
                val split = splitSizeBytes >= 65536L
                if (split) {
                    val onlyFiles = sources.filter { it.isFile }
                    val onlyDirs = sources.filter { it.isDirectory }
                    if (onlyDirs.size == 1 && onlyFiles.isEmpty()) {
                        onProgress(onlyDirs.first().name)
                        zf.createSplitZipFileFromFolder(onlyDirs.first(), params, true, splitSizeBytes)
                    } else {
                        val allFiles = buildList {
                            addAll(onlyFiles)
                            onlyDirs.forEach { d -> d.walkTopDown().filter { it.isFile }.forEach { add(it) } }
                        }
                        allFiles.forEach { onProgress(it.name) }
                        zf.createSplitZipFile(allFiles, params, true, splitSizeBytes)
                    }
                } else {
                    sources.forEach { src ->
                        onProgress(src.name)
                        if (src.isDirectory) zf.addFolder(src, params) else zf.addFile(src, params)
                    }
                }
            }
            Format.SEVEN_Z -> {
                SevenZOutputFile(outputFile).use { sz ->
                    sz.setContentCompression(SevenZMethod.LZMA2)
                    sources.forEach { src -> addFileTo7z(sz, src, src.parentFile ?: src, onProgress) }
                }
            }
            Format.TAR -> {
                TarArchiveOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).apply {
                    setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                }.use { tos ->
                    sources.forEach { src -> addFileToTar(tos, src, src.parentFile ?: src, onProgress) }
                }
            }
            Format.TAR_GZ -> {
                TarArchiveOutputStream(GzipCompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile)))).apply {
                    setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                }.use { tos ->
                    sources.forEach { src -> addFileToTar(tos, src, src.parentFile ?: src, onProgress) }
                }
            }
            Format.TAR_BZ2 -> {
                TarArchiveOutputStream(BZip2CompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile)))).apply {
                    setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                }.use { tos ->
                    sources.forEach { src -> addFileToTar(tos, src, src.parentFile ?: src, onProgress) }
                }
            }
            Format.TAR_XZ -> {
                TarArchiveOutputStream(XZCompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile)))).apply {
                    setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                }.use { tos ->
                    sources.forEach { src -> addFileToTar(tos, src, src.parentFile ?: src, onProgress) }
                }
            }
            Format.TAR_LZ4 -> {
                TarArchiveOutputStream(FramedLZ4CompressorOutputStream(BufferedOutputStream(FileOutputStream(outputFile)))).apply {
                    setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                }.use { tos ->
                    sources.forEach { src -> addFileToTar(tos, src, src.parentFile ?: src, onProgress) }
                }
            }
        }
    }

    private fun addFileTo7z(sz: SevenZOutputFile, file: File, base: File, onProgress: (String) -> Unit) =
        ArchiveStreamHelpers.addFileTo7z(sz, file, base, onProgress)

    private fun addFileToTar(tos: TarArchiveOutputStream, file: File, base: File, onProgress: (String) -> Unit) =
        ArchiveStreamHelpers.addFileToTar(tos, file, base, onProgress)

    fun addFilesToZip(archive: File, files: List<File>, password: String? = null) {
        val pwdChars = password?.takeIf { it.isNotEmpty() }?.toCharArray()
        val zf = if (pwdChars != null) Zip4jFile(archive, pwdChars) else Zip4jFile(archive)
        val params = ZipParameters().apply {
            if (pwdChars != null) {
                isEncryptFiles = true
                encryptionMethod = EncryptionMethod.AES
                aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
        }
        files.forEach { f ->
            if (f.isDirectory) zf.addFolder(f, params) else zf.addFile(f, params)
        }
    }
}
