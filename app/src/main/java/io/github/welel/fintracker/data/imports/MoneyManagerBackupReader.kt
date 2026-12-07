package io.github.welel.fintracker.data.imports

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import io.github.welel.fintracker.data.AccountEntity
import io.github.welel.fintracker.data.AccountFolderEntity
import io.github.welel.fintracker.data.BalanceAdjustmentEntity
import io.github.welel.fintracker.data.CategoryEntity
import io.github.welel.fintracker.data.TagEntity
import io.github.welel.fintracker.data.TransactionEntity
import io.github.welel.fintracker.data.TransactionTagEntity
import io.github.welel.fintracker.data.TransferEntity
import io.github.welel.fintracker.domain.Currency
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.time.DateTimeException
import java.util.zip.CRC32
import java.util.zip.ZipFile
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

internal data class ImportedLedger(
    val baseCurrency: Currency,
    val accounts: List<AccountEntity>,
    val categories: List<CategoryEntity>,
    val transactions: List<TransactionEntity>,
    val balanceAdjustments: List<BalanceAdjustmentEntity>,
    val transfers: List<TransferEntity>,
    val tags: List<TagEntity>,
    val transactionTags: List<TransactionTagEntity>,
    val accountFolders: List<AccountFolderEntity> = emptyList(),
)

internal enum class BackupReadFailure {
    INVALID,
    UNSUPPORTED,
}

internal class BackupReadException(val reason: BackupReadFailure, cause: Throwable? = null) :
    Exception(cause)

internal class MoneyManagerBackupReader(context: Context) {
    private val cacheDir = context.applicationContext.cacheDir

    suspend fun read(
        open: () -> InputStream,
        uncategorizedName: String,
        archiveName: String,
    ): ImportedLedger =
        withContext(Dispatchers.IO) {
            try {
                readBackup(open, uncategorizedName, archiveName, coroutineContext)
            } catch (error: Exception) {
                when (error) {
                    is IOException,
                    is SQLiteException,
                    is JSONException,
                    is DateTimeException,
                    is ArithmeticException,
                    is IllegalArgumentException,
                    is SecurityException ->
                        throw BackupReadException(BackupReadFailure.INVALID, error)
                    else -> throw error
                }
            }
        }

    private fun readBackup(
        open: () -> InputStream,
        uncategorizedName: String,
        archiveName: String,
        context: CoroutineContext,
    ): ImportedLedger {
        val directory =
            Files.createTempDirectory(cacheDir.toPath(), "moneymanager-import-").toFile()
        try {
            val archive = File(directory, "backup.zip")
            open().buffered().use { input ->
                if (!input.readNBytes(PREFIX.size).contentEquals(PREFIX)) {
                    throw BackupReadException(BackupReadFailure.UNSUPPORTED)
                }
                val signature = input.readNBytes(ZIP_LOCAL_SIGNATURE.size)
                require(signature.contentEquals(ZIP_LOCAL_SIGNATURE))
                archive.outputStream().buffered().use { output ->
                    output.write(signature)
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        context.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                    }
                }
            }
            val databaseFile = File(directory, DATABASE_ENTRY)
            extractDatabase(archive, databaseFile, context)
            val flags = SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            return SQLiteDatabase.openDatabase(databaseFile.path, null, flags).use { database ->
                MoneyManagerDatabase(database, context).read(uncategorizedName, archiveName)
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}

private val PREFIX = ByteArray(8) { 8 }
private val ZIP_LOCAL_SIGNATURE = byteArrayOf(0x50, 0x4B, 3, 4)
private const val DATABASE_ENTRY = "MyFinance.db"
private const val METADATA_ENTRY = "backup_meta"
private const val MAX_METADATA_BYTES = 64 * 1024L

private fun extractDatabase(archive: File, database: File, context: CoroutineContext) {
    ZipFile(archive).use { zip ->
        val names = mutableSetOf<String>()
        val metadata = File(database.parentFile, METADATA_ENTRY)
        val entries = zip.entries()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            require(names.add(entry.name))
            val destination =
                when (entry.name) {
                    DATABASE_ENTRY -> database
                    METADATA_ENTRY -> metadata.also { require(entry.size in 1..MAX_METADATA_BYTES) }
                    else -> null
                }
            zip.getInputStream(entry).use { input ->
                destination?.outputStream()?.buffered().use { output ->
                    require(input.copyWithCrc(output, buffer, entry.size, context) == entry.crc)
                }
            }
        }
        require(database.isFile && metadata.isFile)
        val version = JSONObject(metadata.readText(Charsets.UTF_8)).get("version")
        require(version is Int || version is Long)
        if ((version as Number).toLong() != 1L) {
            throw BackupReadException(BackupReadFailure.UNSUPPORTED)
        }
    }
}

private fun InputStream.copyWithCrc(
    output: OutputStream?,
    buffer: ByteArray,
    size: Long,
    context: CoroutineContext,
): Long {
    val crc = CRC32()
    var remaining = size
    while (true) {
        context.ensureActive()
        val count = read(buffer)
        if (count == -1) break
        remaining -= count
        require(remaining >= 0)
        crc.update(buffer, 0, count)
        output?.write(buffer, 0, count)
    }
    require(remaining == 0L)
    return crc.value
}
