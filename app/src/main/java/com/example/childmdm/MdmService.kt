package com.example.childmdm

import android.Manifest
import android.app.*
import android.app.admin.DevicePolicyManager
import android.app.usage.UsageStatsManager
import android.content.*
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.database.*
import java.text.SimpleDateFormat
import java.util.*

class MdmService : Service() {

    private lateinit var rootRef: DatabaseReference
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        rootRef = FirebaseDatabase.getInstance().getReference("child_device")
        listenParentCommands()
        startMonitoringLoop()
    }

    private fun startForegroundNotification() {
        val channelId = "LakshyaMdmChannel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, "System Security Service", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("Lakshya Safety Active")
            .setContentText("Device protection is running")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()
        startForeground(1, notification)
    }

    private fun listenParentCommands() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val compName = ComponentName(this, MyDeviceAdminReceiver::class.java)

        // १. रिमोट स्क्रीन लॉक कमांड
        rootRef.child("lock_screen").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.getValue(Boolean::class.java) == true && dpm.isAdminActive(compName)) {
                    dpm.lockNow()
                    rootRef.child("lock_screen").setValue(false)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        // २. रिमोट सायरन / रिंग कमांड (फोन सायलेंटवर असला तरी मोठ्याने वाजेल)
        rootRef.child("ring_phone").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.getValue(Boolean::class.java) == true) {
                    playLoudRing()
                    rootRef.child("ring_phone").setValue(false)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun playLoudRing() {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
            audioManager.setStreamVolume(AudioManager.STREAM_RING, maxVol, 0)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(applicationContext, uri)
            ringtone.play()
            handler.postDelayed({ if (ringtone.isPlaying) ringtone.stop() }, 10000) // 10 सेकंद वाजेल
        } catch (e: Exception) {}
    }

    private fun startMonitoringLoop() {
        val runnable = object : Runnable {
            override fun run() {
                sendAllDeviceData()
                handler.postDelayed(this, 60000) // दर १ मिनिटाने अपडेट
            }
        }
        handler.post(runnable)
    }

    private fun sendAllDeviceData() {
        val updates = mutableMapOf<String, Any>()

        // १. बॅटरी आणि चार्जिंग स्टेटस
        val batteryStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        updates["battery"] = level
        updates["charging"] = isCharging

        // २. शेवटचे ऑनलाईन (Last Seen)
        val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        updates["last_seen"] = sdf.format(Date())

        // ३. इंटरनेट आणि साउंड मोड
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        updates["network"] = when {
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> "Wi-Fi"
            caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> "Mobile Data"
            else -> "Offline"
        }

        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        updates["sound_mode"] = when (am.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "Silent"
            AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
            else -> "Normal (Ring)"
        }

        // ४. आज सर्वाधिक वापरलेले टॉप ५ अ‍ॅप्स (App Usage)
        updates["app_usage"] = getTopUsedApps()

        // ५. इन्स्टॉल केलेले युजर अ‍ॅप्स
        updates["installed_apps"] = getInstalledUserApps()

        rootRef.updateChildren(updates)

        // ६. लाईव्ह GPS लोकेशन
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            LocationServices.getFusedLocationProviderClient(this)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        rootRef.child("location").setValue(mapOf("lat" to loc.latitude, "lng" to loc.longitude))
                    }
                }
        }
    }

    private fun getTopUsedApps(): Map<String, String> {
        val result = mutableMapOf<String, String>()
        try {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val cal = Calendar.getInstance()
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, cal.timeInMillis, System.currentTimeMillis())
            val pm = packageManager
            stats?.filter { it.totalTimeInForeground > 60000 }
                ?.sortedByDescending { it.totalTimeInForeground }
                ?.take(6)
                ?.forEach { stat ->
                    try {
                        val appName = pm.getApplicationLabel(pm.getApplicationInfo(stat.packageName, 0)).toString()
                            .replace(".", "_")
                        val mins = stat.totalTimeInForeground / 60000
                        result[appName] = "$mins मिनिटे"
                    } catch (e: Exception) {}
                }
        } catch (e: Exception) {}
        return if (result.isEmpty()) mapOf("Info" to "Usage Permission आवश्यक") else result
    }

    private fun getInstalledUserApps(): List<String> {
        val list = mutableListOf<String>()
        try {
            val pm = packageManager
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (app in apps) {
                if ((app.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) == 0) {
                    list.add(pm.getApplicationLabel(app).toString())
                }
            }
        } catch (e: Exception) {}
        return list.sorted()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onBind(intent: Intent?): IBinder? = null
}
