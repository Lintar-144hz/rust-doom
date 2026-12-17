package com.example.doomport.save

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.doomport.game.GameSnapshot
import com.example.doomport.game.SkillLevel
import com.example.doomport.wad.WadCatalogEntry
import com.example.doomport.wad.WadParser
import com.example.doomport.wad.WadType
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SaveSlotInfo(
    val slot: Int,
    val mapName: String,
    val skill: SkillLevel,
    val health: Int,
    val timestampMs: Long,
    val snapshot: GameSnapshot
)

/**
 * Manages persistent save-game slots and imported IWAD/PWAD files in app-private storage.
 */
class SaveGameManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val savesDir: File = File(context.filesDir, "saves").apply { mkdirs() }
    private val wadsDir: File = File(context.filesDir, "wads").apply { mkdirs() }

    fun listSaveSlots(): List<SaveSlotInfo?> {
        return (0 until 6).map { slot ->
            val file = File(savesDir, "slot_$slot.json")
            if (!file.exists()) null
            else runCatching {
                json.decodeFromString<SaveSlotInfo>(file.readText())
            }.getOrNull()
        }
    }

    fun saveToSlot(slot: Int, snapshot: GameSnapshot): SaveSlotInfo {
        val info = SaveSlotInfo(
            slot = slot,
            mapName = snapshot.mapName,
            skill = snapshot.skill,
            health = snapshot.health,
            timestampMs = System.currentTimeMillis(),
            snapshot = snapshot
        )
        val file = File(savesDir, "slot_$slot.json")
        file.writeText(json.encodeToString(info))
        return info
    }

    fun loadFromSlot(slot: Int): GameSnapshot? {
        val file = File(savesDir, "slot_$slot.json")
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<SaveSlotInfo>(file.readText()).snapshot
        }.getOrNull()
    }

    fun deleteSlot(slot: Int) {
        File(savesDir, "slot_$slot.json").delete()
    }

    fun importWadFromUri(uri: Uri): Result<WadCatalogEntry> {
        return runCatching {
            val name = queryDisplayName(uri) ?: "imported_${System.currentTimeMillis()}.wad"
            val safeName = name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(wadsDir, safeName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("Unable to open selected WAD stream")

            val bytes = dest.readBytes()
            val parsed = WadParser.parse(bytes, safeName)
            val maps = discoverMapNames(parsed.lumps.map { it.name })
            WadCatalogEntry(
                id = dest.absolutePath,
                displayName = safeName,
                isBuiltIn = false,
                wadType = parsed.type,
                lumpCount = parsed.lumps.size,
                mapNames = maps,
                fileSizeBytes = bytes.size.toLong(),
                localPath = dest.absolutePath
            )
        }
    }

    fun listImportedWads(): List<WadCatalogEntry> {
        val files = wadsDir.listFiles { f -> f.isFile && f.name.lowercase().endsWith(".wad") } ?: return emptyList()
        return files.mapNotNull { file ->
            runCatching {
                val bytes = file.readBytes()
                val parsed = WadParser.parse(bytes, file.name)
                WadCatalogEntry(
                    id = file.absolutePath,
                    displayName = file.name,
                    isBuiltIn = false,
                    wadType = parsed.type,
                    lumpCount = parsed.lumps.size,
                    mapNames = discoverMapNames(parsed.lumps.map { it.name }),
                    fileSizeBytes = bytes.size.toLong(),
                    localPath = file.absolutePath
                )
            }.getOrNull()
        }.sortedBy { it.displayName }
    }

    fun deleteImportedWad(path: String) {
        val f = File(path)
        if (f.parentFile?.absolutePath == wadsDir.absolutePath) {
            f.delete()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                return cursor.getString(idx)
            }
        }
        return uri.lastPathSegment
    }

    private fun discoverMapNames(names: List<String>): List<String> {
        val out = LinkedHashSet<String>()
        for (i in 0 until names.size - 1) {
            val n = names[i]
            val isExMx = n.length == 4 && n[0] == 'E' && n[2] == 'M' && n[1].isDigit() && n[3].isDigit()
            val isMapxx = n.length == 5 && n.startsWith("MAP") && n[3].isDigit() && n[4].isDigit()
            if ((isExMx || isMapxx) && names[i + 1] == "THINGS") {
                out.add(n)
            }
        }
        return out.toList()
    }
}
