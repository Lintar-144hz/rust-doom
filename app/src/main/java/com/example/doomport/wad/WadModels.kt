package com.example.doomport.wad

enum class WadType {
    IWAD,
    PWAD
}

data class WadLump(
    val name: String,
    val offset: Int,
    val size: Int,
    val data: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WadLump) return false
        return name == other.name && offset == other.offset && size == other.size
    }

    override fun hashCode(): Int {
        var result = name.hashCode()
        result = 31 * result + offset
        result = 31 * result + size
        return result
    }
}

data class WadFile(
    val sourceName: String,
    val type: WadType,
    val lumps: List<WadLump>
)

data class DoomPatch(
    val width: Int,
    val height: Int,
    val leftOffset: Int,
    val topOffset: Int,
    /** Column-major pixel indices (-1 means transparent) */
    val pixels: IntArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DoomPatch) return false
        return width == other.width && height == other.height
    }

    override fun hashCode(): Int = 31 * width + height
}

data class WallTexture(
    val name: String,
    val width: Int,
    val height: Int,
    /** Row-major palette indices (-1 transparent) */
    val pixels: IntArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WallTexture) return false
        return name == other.name && width == other.width && height == other.height
    }

    override fun hashCode(): Int = name.hashCode()
}

data class FlatTexture(
    val name: String,
    /** 64x64 = 4096 palette indices (0..255) */
    val pixels: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FlatTexture) return false
        return name == other.name
    }

    override fun hashCode(): Int = name.hashCode()
}

data class DmxSound(
    val name: String,
    val sampleRate: Int,
    /** Unsigned 8-bit PCM samples */
    val samples: ByteArray
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DmxSound) return false
        return name == other.name && sampleRate == other.sampleRate
    }

    override fun hashCode(): Int = name.hashCode()
}

data class WadCatalogEntry(
    val id: String,
    val displayName: String,
    val isBuiltIn: Boolean,
    val wadType: WadType,
    val lumpCount: Int,
    val mapNames: List<String>,
    val fileSizeBytes: Long,
    val localPath: String? = null
)
