package mihon.core.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import me.zhanghai.android.libarchive.ArchiveException
import java.io.Closeable
import java.io.FilterInputStream
import java.io.InputStream

class ArchiveReader(pfd: ParcelFileDescriptor) : Closeable {
    private val size = pfd.statSize
    private val address = Os.mmap(0, size, OsConstants.PROT_READ, OsConstants.MAP_PRIVATE, pfd.fileDescriptor, 0)

    fun <T> useEntries(block: (Sequence<ArchiveEntry>) -> T): T = ArchiveInputStream(address, size).use {
        block(generateSequence { it.getNextEntry() })
    }

    fun getInputStream(entryName: String): InputStream? {
        val archive = ArchiveInputStream(address, size)
        try {
            while (true) {
                val entry = archive.getNextEntry() ?: break
                if (entry.name == entryName) {
                    return archive
                }
            }
        } catch (e: ArchiveException) {
            archive.close()
            throw e
        }
        archive.close()
        return null
    }

    /**
     * Reads the entries named in [entryNames] in a single pass over the archive, which [getInputStream] would read
     * from the start once per entry. Entries not found are left out of the result. The pass ends early once
     * [isDone] holds for what was read so far.
     */
    fun <T> readEntries(
        entryNames: Set<String>,
        isDone: (Map<String, T>) -> Boolean = { false },
        read: (name: String, stream: InputStream) -> T,
    ): Map<String, T> {
        val result = mutableMapOf<String, T>()
        if (entryNames.isEmpty()) return result
        ArchiveInputStream(address, size).use { archive ->
            // Readers such as Jsoup close the stream when done, which would free the archive mid-pass
            val entryStream = object : FilterInputStream(archive) {
                override fun close() = Unit
            }
            while (result.size < entryNames.size && !isDone(result)) {
                val entry = archive.getNextEntry() ?: break
                if (entry.isFile && entry.name in entryNames && entry.name !in result) {
                    result[entry.name] = read(entry.name, entryStream)
                }
            }
        }
        return result
    }

    override fun close() {
        Os.munmap(address, size)
    }
}
