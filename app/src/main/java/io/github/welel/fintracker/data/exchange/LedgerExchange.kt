package io.github.welel.fintracker.data.exchange

import android.content.Context
import java.io.BufferedInputStream
import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import java.util.zip.CheckedInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val DATA = "data.json"
private const val MAX_JSON_BYTES = 32L * 1024 * 1024
private const val MAX_ZIP_BYTES = 64L * 1024 * 1024
private val DOCUMENTS =
    listOf(
        "README.md",
        "schema.json",
        "docs/labels.md",
        "docs/finance.md",
        "docs/icons.json",
        "docs/relabel.py",
    )

internal class LedgerExchange(context: Context) {
    private val cache = context.applicationContext.cacheDir.toPath()
    private val assets = context.applicationContext.assets

    suspend fun read(open: () -> InputStream): LedgerSnapshot =
        withContext(Dispatchers.IO) {
            readLedgerFile(open, cache) { coroutineContext.ensureActive() }
        }

    suspend fun write(snapshot: LedgerSnapshot, open: () -> OutputStream) =
        withContext(Dispatchers.IO) {
            writeLedgerArchive(snapshot, open, { assets.open("ledger-exchange/$it") }) {
                coroutineContext.ensureActive()
            }
        }
}

internal fun readLedgerFile(
    open: () -> InputStream,
    cache: Path,
    checkpoint: () -> Unit = {},
): LedgerSnapshot =
    open().buffered().use { input ->
        input.mark(2)
        val zip = input.read() == 'P'.code && input.read() == 'K'.code
        input.reset()
        if (zip) readZip(input, cache, checkpoint) else readUtf8(input, checkpoint)
    }

private fun readZip(
    input: BufferedInputStream,
    cache: Path,
    checkpoint: () -> Unit,
): LedgerSnapshot {
    val temporary = Files.createTempFile(cache, "ledger-exchange-", ".zip")
    try {
        Files.newOutputStream(temporary).use { output ->
            LimitedInput(input, MAX_ZIP_BYTES, checkpoint).copyTo(output)
        }
        return ZipFile(temporary.toFile()).use { archive ->
            val candidates =
                archive
                    .entries()
                    .asSequence()
                    .filter {
                        checkpoint()
                        // Reject competing copies, including unsafe/alternate paths.
                        it.name.replace('\\', '/').substringAfterLast('/') == DATA
                    }
                    .take(2)
                    .toList()
            val entry =
                candidates.singleOrNull()?.takeIf { it.name == DATA && !it.isDirectory }
                    ?: invalid("$", LedgerFormatProblem.INVALID_ARCHIVE)
            if (entry.size > MAX_JSON_BYTES) invalid("$", LedgerFormatProblem.TOO_LARGE)
            val checksum = CRC32()
            archive.getInputStream(entry).use {
                val checked = CheckedInputStream(it, checksum)
                val snapshot = readUtf8(checked, checkpoint)
                if (checksum.value != entry.crc) invalid("$", LedgerFormatProblem.INVALID_ARCHIVE)
                snapshot
            }
        }
    } catch (_: ZipException) {
        invalid("$", LedgerFormatProblem.INVALID_ARCHIVE)
    } finally {
        Files.deleteIfExists(temporary)
    }
}

private fun readUtf8(input: InputStream, checkpoint: () -> Unit): LedgerSnapshot =
    readLedgerJson(
        InputStreamReader(
            LimitedInput(input, MAX_JSON_BYTES, checkpoint),
            Charsets.UTF_8.newDecoder(),
        ),
        checkpoint,
    )

internal fun writeLedgerArchive(
    snapshot: LedgerSnapshot,
    open: () -> OutputStream,
    document: (String) -> InputStream,
    checkpoint: () -> Unit = {},
) {
    ZipOutputStream(open().buffered()).use { archive ->
        for (name in DOCUMENTS) {
            checkpoint()
            archive.putNextEntry(ZipEntry(name))
            document(name).use { it.copyTo(archive) }
            archive.closeEntry()
        }
        archive.putNextEntry(ZipEntry(DATA))
        val bounded =
            object : FilterOutputStream(archive) {
                private var size = 0L

                private fun count(bytes: Int) {
                    size += bytes
                    if (size > MAX_JSON_BYTES) invalid("$", LedgerFormatProblem.TOO_LARGE)
                }

                override fun write(bytes: ByteArray, offset: Int, length: Int) {
                    checkpoint()
                    count(length)
                    out.write(bytes, offset, length)
                }

                override fun write(byte: Int) {
                    checkpoint()
                    count(1)
                    out.write(byte)
                }

                override fun close() = flush()
            }
        bounded.bufferedWriter(Charsets.UTF_8).use { writeLedgerJson(it, snapshot, checkpoint) }
        archive.closeEntry()
    }
}

private class LimitedInput(
    source: InputStream,
    private val limit: Long,
    private val checkpoint: () -> Unit,
) : FilterInputStream(source) {
    private var size = 0L

    private fun count(read: Int): Int {
        if (read > 0) size += read
        if (size > limit) invalid("$", LedgerFormatProblem.TOO_LARGE)
        return read
    }

    override fun read(): Int {
        checkpoint()
        val byte = super.read()
        if (byte >= 0) count(1)
        return byte
    }

    override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
        checkpoint()
        return count(super.read(bytes, offset, length.coerceAtMost((limit - size + 1).toInt())))
    }
}
