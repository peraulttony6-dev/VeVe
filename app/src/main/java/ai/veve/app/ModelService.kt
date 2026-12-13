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
            val dir = applicationInfo.nativeLibraryDir
            ProcessBuilder(
                File(dir, "libllamaserver.so").absolutePath,
                "-m", "/sdcard/Download/veve/model/m.gguf",
                "--mmproj", "/sdcard/Download/veve/model/mmproj.gguf",
                "--image-min-tokens", "1024",
                "-c", "8192",
                "--host", "127.0.0.1", "--port", "8080",
                "-ngl", "99", "-t", "4"
            ).apply { environment()["LD_LIBRARY_PATH"] = dir }
                .redirectErrorStream(true).start()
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
