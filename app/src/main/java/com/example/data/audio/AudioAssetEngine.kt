package com.example.data.audio

import android.content.Context
import android.net.Uri
import com.example.R
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ArtworkMapper {
    fun resolveDrawableRes(resName: String?): Int {
        return when (resName) {
            "img_cover_neon_pulse" -> R.drawable.img_cover_neon_pulse_1796692558434
            "img_cover_afro_sunset" -> R.drawable.img_cover_afro_sunset_1796692559817
            "img_cover_obsidian_echo" -> R.drawable.img_cover_obsidian_echo_1796692559612
            "img_cover_lofi_rain" -> R.drawable.img_cover_lofi_rain_1796692560751
            else -> R.drawable.img_cover_neon_pulse_1796692558434
        }
    }
}

object AudioAssetEngine {

    /**
     * Exports a trimmed segment (up to 30 seconds) from a local WAV or copies a local audio file
     * into app's ringtones directory.
     */
    fun exportRingtoneSegment(
        context: Context,
        sourcePath: String,
        outputName: String,
        startSec: Int,
        lengthSec: Int = 30
    ): Result<File> = runCatching {
        val outDir = File(context.filesDir, "van_ringtones").apply { mkdirs() }
        val safeName = outputName.replace(Regex("[^A-Za-z0-9_\\-]"), "_").take(32)

        val sourceFile = File(sourcePath)
        if (sourceFile.exists() && sourcePath.endsWith(".wav", ignoreCase = true) && sourceFile.length() > 44) {
            val outFile = File(outDir, "${safeName}_ringtone.wav")
            val bytes = sourceFile.readBytes()
            val sampleRate = 22050
            val dataOffset = 44
            val bytesPerSecond = sampleRate * 2
            val startByte = (dataOffset + startSec * bytesPerSecond).coerceIn(dataOffset, bytes.size)
            val endByte = (startByte + lengthSec * bytesPerSecond).coerceAtMost(bytes.size)
            val slice = if (endByte > startByte) bytes.copyOfRange(startByte, endByte) else bytes.copyOfRange(dataOffset, bytes.size)
            writeWavFile(outFile, slice, sampleRate, 1, 16)
            return@runCatching outFile
        }

        if (sourcePath.startsWith("content://")) {
            val outFile = File(outDir, "${safeName}_ringtone.m4a")
            context.contentResolver.openInputStream(Uri.parse(sourcePath))?.use { input ->
                FileOutputStream(outFile).use { out -> input.copyTo(out) }
            } ?: error("Unable to read selected local audio file")
            return@runCatching outFile
        }

        if (sourceFile.exists()) {
            val ext = sourceFile.extension.ifBlank { "m4a" }
            val outFile = File(outDir, "${safeName}_ringtone.$ext")
            sourceFile.copyTo(outFile, overwrite = true)
            return@runCatching outFile
        }

        error("Download the full track offline before exporting a ringtone.")
    }

    fun writeWavFile(
        file: File,
        pcmData: ByteArray,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + pcmData.size)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray())
            putInt(pcmData.size)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(pcmData)
        }
    }
}
