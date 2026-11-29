package com.example.childmdm

import android.Manifest
import android.app.*
import android.app.admin.DevicePolicyManager
import android.content.*
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import android.provider.Settings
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
    private var lastSavedLocTime = 0L

    override fun onCreate() {
        super.onCreate()
        startForegroundNotification()
        val devId = Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: "unknown_device"
        rootRef = FirebaseDatabase.getInstance().getReference("devices").child(devId)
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
            .setOngoing(true)
            .build()
        startForeground(1, notification)
    }

    private fun listenParentCommands() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val compName = ComponentName(this, MyDeviceAdminReceiver::class.java)

        rootRef.child("lock_screen").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.getValue(Boolean::class.java) == true && dpm.isAdminActive(compName)) {
                    dpm.lockNow()
                    rootRef.child("lock_screen").setValue(false)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        rootRef.child("ring_phone").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (snapshot.getValue(Boolean::class.java) == true) {
                    playLoudRing()
                    rootRef.child("ring_phone").setValue(false)
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })

        rootRef.child("parent_message").addValueEventListener(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val msg = snapshot.getValue(String::class.java) ?: ""
                if (msg.isNotEmpty()) {
                    showParentAlertNotification(msg)
                    rootRef.child("parent_message").setValue("")
                }
            }
            override fun onCancelled(error: DatabaseError) {}
        })
    }

    private fun showParentAlertNotification(message: String) {
        try {
            val channelId = "ParentAlertChannel"
            val nm = getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(channelId, "Important Parent Messages", NotificationManager.IMPORTANCE_HIGH)
                nm.createNotificationChannel(channel)
            }
            val notif = NotificationCompat.Builder(this, channelId)
                .setContentTitle("Parent Alert Message:")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setAutoCancel(true)
                .build()
            nm.notify(202, notif)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(applicationContext, uri)?.play()
        } catch (e: Exception) {}
    }

    private fun playLoudRing() {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING)
            audioManager.setStreamVolume(AudioManager.STREAM_RING, maxVol, 0)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val ringtone = RingtoneManager.getRingtone(applicationContext, uri)
            ringtone.play()
            handler.postDelayed({ if (ringtone.isPlaying) ringtone.stop() }, 10000)
        } catch (e: Exception) {}
    }

    private fun startMonitoringLoop() {
        val runnable = object : Runnable {
            override fun run() {
                sendAllDeviceData()
                handler.postDelayed(this, 60000)
            }
        }
        handler.post(runnable)
    }

    private fun sendAllDeviceData() {
        val updates = mutableMapOf<String, Any>()
        updates["device_name"] = "${Build.MANUFACTURER.uppercase()} ${Build.MODEL}"

        val batteryStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        updates["battery"] = level
        updates["charging"] = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        val sdf = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault())
        updates["last_seen"] = sdf.format(Date())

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

        updates["installed_apps"] = getInstalledUserApps()
        rootRef.updateChildren(updates)

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            LocationServices.getFusedLocationProviderClient(this)
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        val locMap = mapOf("lat" to loc.latitude, "lng" to loc.longitude)
                        rootRef.child("location").setValue(locMap)
                        val now = System.currentTimeMillis()
                        if (now - lastSavedLocTime > 15 * 60 * 1000) {
                            lastSavedLocTime = now
                            val histKey = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                            rootRef.child("location_history").child(histKey).setValue(locMap)
                        }
                    }
                }
        }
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
