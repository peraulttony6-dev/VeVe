package ai.veve.app

import android.app.*
import android.content.Intent
import android.os.IBinder
import java.io.File

class ModelService : Service() {

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        startForeground(1, notif())
        if (running) return START_STICKY
        running = true

        Thread {
            val log = File("/sdcard/Download/veve/server.log")
            try {
                val dir = applicationInfo.nativeLibraryDir
                val bin = File(dir, "libllamaserver.so")
                bin.setExecutable(true)

                val runDir = File(filesDir, "libs").apply { mkdirs() }
                runCatching {
                    assets.list("libs")?.forEach { n ->
                        val out = File(runDir, n)
                        if (!out.exists()) assets.open("libs/$n").use { inp ->
                            out.outputStream().use { o -> inp.copyTo(o) }
                        }
                    }
                }

                File(dir).listFiles()?.forEach { lib ->
                    for (v in arrayOf("0", "1")) {
                        val link = File(runDir, lib.name + "." + v)
                        if (!link.exists()) runCatching {
                            Runtime.getRuntime()
                                .exec(arrayOf("/system/bin/ln", "-sf", lib.absolutePath, link.absolutePath))
                                .waitFor()
                        }
                    }
                }

                ProcessBuilder(
                    bin.absolutePath,
                    "-m", "/sdcard/Download/veve/model/m.gguf",
                    "--mmproj", "/sdcard/Download/veve/model/mmproj.gguf",
                    "--image-min-tokens", "1024",
                    "-c", "8192",
                    "--host", "127.0.0.1", "--port", "8080",
                    "-ngl", "99", "-t", "4"
                ).apply {
                    environment()["LD_LIBRARY_PATH"] = runDir.absolutePath + ":" + dir
                    redirectErrorStream(true)
                    redirectOutput(ProcessBuilder.Redirect.appendTo(log))
                }.start()
            } catch (e: Exception) {
                log.appendText("EX: " + e.stackTraceToString())
            }
        }.start()

        return START_STICKY
    }

    private fun notif(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("veve", "VeVe", 2))
        return Notification.Builder(this, "veve")
            .setContentTitle("VeVe")
            .setContentText("Running locally")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .build()
    }

    override fun onBind(i: Intent?): IBinder? = null

    companion object { var running = false }
}
