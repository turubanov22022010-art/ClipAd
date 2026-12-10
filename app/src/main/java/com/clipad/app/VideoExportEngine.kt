package com.clipad.app

import android.content.Context
import android.net.Uri
import android.graphics.Color
import androidx.documentfile.provider.DocumentFile
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

class VideoExportEngine(private val context: Context) {
    data class Settings(
        val cropProgress: Int,
        val keyColor: Int,
        val tolerance: Int,
        val overlayX: Float,
        val overlayY: Float,
        val overlayWidth: Int,
        val overlayHeight: Int,
        val useAlpha: Boolean,
        val outputHeight: Int
    )


    fun createPreview(
        sourceUri: Uri,
        adUri: Uri,
        settings: Settings,
        onProgress: (String) -> Unit
    ): File {
        val workDir = File(context.cacheDir, "clipad_preview").apply {
            deleteRecursively()
            mkdirs()
        }
        onProgress("Копирую исходное видео…")
        val source = copyToCache(sourceUri, File(workDir, "source.mp4")) { done, total ->
            onProgress(copyProgress("Исходник", done, total))
        }
        onProgress("Копирую рекламный ролик…")
        val ad = copyToCache(adUri, File(workDir, "ad.mp4")) { done, total ->
            onProgress(copyProgress("Реклама", done, total))
        }
        onProgress("Проверяю длительность исходника…")
        val sourceDuration = probeDuration(source.absolutePath)
        onProgress("Проверяю длительность рекламы…")
        val adDuration = probeDuration(ad.absolutePath)
        val segment = SegmentPlanner.create(sourceDuration, adDuration).firstOrNull()
            ?: error("В исходнике нет ни одной полной минуты для предпросмотра.")
        val freeze = File(workDir, "freeze.png")
        onProgress("Создаю стоп-кадр для предпросмотра…")
        val freezeSession = FFmpegKit.executeWithArguments(arrayOf(
            "-y", "-ss", seconds(segment.adInsertAtMs), "-i", source.absolutePath,
            "-frames:v", "1", "-update", "1", freeze.absolutePath
        ))
        check(ReturnCode.isSuccess(freezeSession.returnCode)) {
            "Не удалось создать стоп-кадр: ${freezeSession.failStackTrace ?: freezeSession.allLogsAsString}"
        }
        val preview = File(workDir, "preview.mp4")
        onProgress("Рендерю предпросмотр первого фрагмента…")
        val render = executeWithProgress(buildRenderArguments(
            source.absolutePath, ad.absolutePath, freeze.absolutePath,
            preview.absolutePath, segment.adInsertAtMs - 5_000L, adDuration, settings,
            hasAudio(source.absolutePath), hasAudio(ad.absolutePath),
            beforeDurationMs = 5_000L, afterDurationMs = 5_000L
        ), "Предпросмотр", 10_000L + adDuration, onProgress)
        check(ReturnCode.isSuccess(render.returnCode)) {
            "Ошибка предпросмотра: ${render.failStackTrace ?: render.allLogsAsString}"
        }
        check(preview.exists() && preview.length() > 0L) {
            "FFmpeg не создал файл предпросмотра."
        }
        return preview
    }

    fun export(
        sourceUri: Uri,
        adUri: Uri,
        outputTreeUri: Uri,
        settings: Settings,
        onProgress: (String) -> Unit
    ): List<String> {
        val workDir = File(context.cacheDir, "clipad_export").apply {
            deleteRecursively()
            mkdirs()
        }
        onProgress("Копирую исходное видео…")
        val source = copyToCache(sourceUri, File(workDir, "source.mp4")) { done, total ->
            onProgress(copyProgress("Исходник", done, total))
        }
        onProgress("Копирую рекламный ролик…")
        val ad = copyToCache(adUri, File(workDir, "ad.mp4")) { done, total ->
            onProgress(copyProgress("Реклама", done, total))
        }
        onProgress("Анализирую исходное видео…")
        val sourceDuration = probeDuration(source.absolutePath)
        onProgress("Анализирую рекламный ролик…")
        val adDuration = probeDuration(ad.absolutePath)
        val segments = SegmentPlanner.create(sourceDuration, adDuration)
        val sourceHasAudio = hasAudio(source.absolutePath)
        val adHasAudio = hasAudio(ad.absolutePath)
        val target = DocumentFile.fromTreeUri(context, outputTreeUri)
            ?: error("Не удалось открыть выбранную папку сохранения.")

        val completed = mutableListOf<String>()
        segments.forEach { segment ->
            onProgress("Подготовка фрагмента ${segment.index} из ${segments.size}…")
            val freeze = File(workDir, "freeze_${segment.index}.png")
            val freezeSession = FFmpegKit.executeWithArguments(arrayOf(
                "-y", "-ss", seconds(segment.adInsertAtMs), "-i", source.absolutePath,
                "-frames:v", "1", "-update", "1", freeze.absolutePath
            ))
            check(ReturnCode.isSuccess(freezeSession.returnCode)) {
                "Не удалось создать стоп-кадр фрагмента ${segment.index}: ${freezeSession.failStackTrace ?: freezeSession.allLogsAsString}"
            }

            val tempOutput = File(workDir, "clip_${segment.index}.mp4")
            val command = buildRenderArguments(
                source.absolutePath, ad.absolutePath, freeze.absolutePath,
                tempOutput.absolutePath, segment.sourceStartMs, adDuration, settings,
                sourceHasAudio, adHasAudio
            )
            onProgress("Рендер фрагмента ${segment.index} из ${segments.size}…")
            val expectedDuration = 60_000L + adDuration
            val render = executeWithProgress(command, "Фрагмент " + segment.index + "/" + segments.size, expectedDuration, onProgress)
            check(ReturnCode.isSuccess(render.returnCode)) {
                "Ошибка рендера фрагмента ${segment.index}: ${render.failStackTrace ?: render.allLogsAsString}"
            }
            check(tempOutput.exists() && tempOutput.length() > 0L) {
                "FFmpeg завершился без выходного MP4 для фрагмента ${segment.index}."
            }

            val name = "ClipAd_${String.format(Locale.US, "%03d", segment.index)}.mp4"
            val document = target.createFile("video/mp4", name)
                ?: error("Не удалось создать файл $name в выбранной папке.")
            context.contentResolver.openOutputStream(document.uri, "w")?.use { output ->
                tempOutput.inputStream().use { input -> input.copyTo(output) }
            } ?: error("Не удалось записать $name в выбранную папку.")
            completed += name
            tempOutput.delete()
            freeze.delete()
            onProgress("Готово: ${completed.size} из ${segments.size}")
        }
        workDir.deleteRecursively()
        return completed
    }

    private fun buildRenderArguments(
        source: String,
        ad: String,
        freeze: String,
        output: String,
        startMs: Long,
        adDurationMs: Long,
        settings: Settings,
        sourceHasAudio: Boolean,
        adHasAudio: Boolean,
        beforeDurationMs: Long = 30_000L,
        afterDurationMs: Long = 30_000L
    ): Array<String> {
        val adSeconds = seconds(adDurationMs)
        val beforeSeconds = seconds(beforeDurationMs)
        val afterSeconds = seconds(afterDurationMs)
        val totalDurationMs = beforeDurationMs + adDurationMs + afterDurationMs
        val start = seconds(startMs)
        val resume = seconds(startMs + beforeDurationMs)
        val color = String.format(Locale.US, "0x%02X%02X%02X",
            Color.red(settings.keyColor), Color.green(settings.keyColor), Color.blue(settings.keyColor))
        val similarity = (settings.tolerance.coerceIn(0, 255) / 1000.0).coerceIn(0.01, 0.25)
        val outH = if (settings.outputHeight >= 1920) 1920 else 1280
        val outW = if (outH == 1920) 1080 else 720
        val bitrate = if (outH == 1920) "18M" else "10M"
        val overlayW = (settings.overlayWidth / 300.0 * outW).toInt().coerceIn(80, outW)
        val overlayH = (settings.overlayHeight / 533.0 * outH).toInt().coerceIn(45, outH)
        val overlayX = (settings.overlayX / 300.0 * outW).toInt().coerceIn(0, outW - overlayW)
        val overlayY = (settings.overlayY / 533.0 * outH).toInt().coerceIn(0, outH - overlayH)
        val cropX = settings.cropProgress.coerceIn(0, 200)
        val sourceAudio = if (sourceHasAudio) "[0:a:0]" else "[3:a:0]"
        val adAudio = if (adHasAudio) "[1:a:0]" else "[4:a:0]"

        val sourceVideo = "scale=$outW:$outH:force_original_aspect_ratio=increase:force_divisible_by=2:flags=lanczos,crop=$outW:$outH:(iw-$outW)*$cropX/200:(ih-$outH)/2,setsar=1,fps=30,format=yuv420p"
        val filter = buildString {
            append("[0:v]trim=start=$start:duration=$beforeSeconds,setpts=PTS-STARTPTS,$sourceVideo[vbefore];")
            append("[2:v]trim=duration=$adSeconds,setpts=PTS-STARTPTS,$sourceVideo[freeze];")
            if (settings.useAlpha) {
                append("[1:v]trim=duration=$adSeconds,setpts=PTS-STARTPTS,scale=$overlayW:$overlayH:flags=lanczos,format=rgba[adkey];")
            } else {
                append("[1:v]trim=duration=$adSeconds,setpts=PTS-STARTPTS,scale=$overlayW:$overlayH:flags=lanczos,chromakey=$color:$similarity:0.06,format=rgba[adkey];")
            }
            append("[freeze][adkey]overlay=x=$overlayX:y=$overlayY:eof_action=pass:format=auto,trim=duration=$adSeconds,setpts=PTS-STARTPTS,format=yuv420p[vad];")
            append("[0:v]trim=start=$resume:duration=$afterSeconds,setpts=PTS-STARTPTS,$sourceVideo[vafter];")
            append("[vbefore][vad][vafter]concat=n=3:v=1:a=0[vout];")
            append("$sourceAudio" + "atrim=start=$start:duration=$beforeSeconds,aresample=48000,aformat=sample_rates=48000:channel_layouts=stereo,asetpts=PTS-STARTPTS[abefore];")
            append("$adAudio" + "atrim=duration=$adSeconds,aresample=48000,aformat=sample_rates=48000:channel_layouts=stereo,asetpts=PTS-STARTPTS[aad];")
            append("$sourceAudio" + "atrim=start=$resume:duration=$afterSeconds,aresample=48000,aformat=sample_rates=48000:channel_layouts=stereo,asetpts=PTS-STARTPTS[aafter];")
            append("[abefore][aad][aafter]concat=n=3:v=0:a=1[aout]")
        }
        return arrayOf(
            "-y", "-i", source, "-i", ad, "-loop", "1", "-framerate", "30",
            "-t", adSeconds, "-i", freeze,
            "-f", "lavfi", "-t", seconds(totalDurationMs), "-i", "anullsrc=channel_layout=stereo:sample_rate=48000",
            "-f", "lavfi", "-t", adSeconds, "-i", "anullsrc=channel_layout=stereo:sample_rate=48000",
            "-filter_complex", filter,
            "-map", "[vout]", "-map", "[aout]",
            "-c:v", "h264_mediacodec", "-b:v", bitrate, "-maxrate", if (outH == 1920) "22M" else "12M", "-bufsize", if (outH == 1920) "36M" else "20M", "-r", "30", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "192k", "-ar", "48000",
            "-movflags", "+faststart", "-t", seconds(totalDurationMs), output
        )
    }

    private fun hasAudio(path: String): Boolean {
        val session = FFprobeKit.executeWithArguments(arrayOf(
            "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=codec_type", "-of", "csv=p=0", path
        ))
        return ReturnCode.isSuccess(session.returnCode) && !session.output.isNullOrBlank()
    }

    private fun probeDuration(path: String): Long {
        val session = FFprobeKit.executeWithArguments(arrayOf(
            "-v", "error", "-show_entries", "format=duration", "-of", "default=noprint_wrappers=1:nokey=1", path
        ))
        check(ReturnCode.isSuccess(session.returnCode)) { "Не удалось прочитать длительность видео: ${session.allLogsAsString}" }
        val seconds = session.output?.trim()?.toDoubleOrNull()
            ?: error("FFprobe не вернул длительность видео.")
        return (seconds * 1000.0).toLong()
    }

    private fun executeWithProgress(
        arguments: Array<String>,
        label: String,
        expectedDurationMs: Long,
        onProgress: (String) -> Unit
    ): com.arthenica.ffmpegkit.FFmpegSession {
        val latch = java.util.concurrent.CountDownLatch(1)
        var completed: com.arthenica.ffmpegkit.FFmpegSession? = null
        FFmpegKit.executeWithArgumentsAsync(
            arguments,
            { session -> completed = session; latch.countDown() },
            { },
            { statistics ->
                val time = statistics.time.coerceAtLeast(0.0)
                val percent = if (expectedDurationMs > 0L) {
                    ((time * 100.0) / expectedDurationMs.toDouble()).toLong().coerceIn(0L, 99L)
                } else 0L
                onProgress("$label: рендеринг $percent%")
            }
        )
        latch.await()
        return completed ?: error("FFmpeg завершился без результата.")
    }

    private fun copyToCache(
        uri: Uri,
        destination: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): File {
        val total = context.contentResolver.query(
            uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
        } ?: -1L
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(1024 * 1024)
                var copied = 0L
                var lastReported = 0L
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    copied += count
                    if (copied - lastReported >= 8L * 1024L * 1024L || (total > 0L && copied >= total)) {
                        onProgress(copied, total)
                        lastReported = copied
                    }
                }
                onProgress(copied, total)
            }
        } ?: error("Не удалось прочитать выбранный видеофайл.")
        check(destination.length() > 0L) { "Выбранный видеофайл пустой." }
        return destination
    }

    private fun copyProgress(label: String, done: Long, total: Long): String {
        val copiedMb = done / (1024L * 1024L)
        return if (total > 0L) {
            "$label: копирование $copiedMb из ${total / (1024L * 1024L)} МБ"
        } else "$label: скопировано $copiedMb МБ"
    }

    private fun seconds(ms: Long): String = String.format(Locale.US, "%.3f", ms / 1000.0)
}
